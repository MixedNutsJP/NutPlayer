package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.domain.audio.AudioOutput
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackOrder
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.RepeatMode
import com.mixednuts.nutplayer.domain.result.AppError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

/**
 * Windows 版の再生エンジン（docs/adr/0040）。
 *
 * **[PlaybackController] を実装する**ので、`shared` の UseCase
 * （`PlayAlbumUseCase` など）がそのまま使える。Android 版の `PlaybackConnection`
 * と同じ口を持ち、中身が Media3 か miniaudio かだけが違う。
 *
 * ## スレッド
 *
 * ```
 * UI スレッド ──[PlayerCommand]──▶ 再生スレッド ──▶ AudioPump ──▶ C のリング ──▶ WASAPI
 *            ◀──[StateFlow]────                                        （RT スレッド）
 * ```
 *
 * 要求は不変値のキューで渡し、状態は `StateFlow` で返す。**共有可変状態を持たない。**
 * 再生スレッドの中の状態は [Engine] に畳んで引数で持ち回るので、`var` が1つも出ない
 * （docs/06 §1.2）。
 */
class DesktopPlayer(
    private val sources: AudioSourceFactory,
    private val random: Random = Random.Default,
    initialVolume: PlaybackVolume = PlaybackVolume.Full,
    initialOutput: OutputSettings = OutputSettings.Default,
    initialEffects: EffectSettings = EffectSettings.Default,
    /**
     * 壊れていた曲の置き場を捨てる（docs/adr/0073 決定2）。
     *
     * **再生エンジンは置き場を知らない。** 捨てる手は外から渡す
     * （`AudioSourceFactory` と同じ考え方）。消せたかを返す。
     */
    private val discardCache: (TrackId) -> Boolean = { false },
) : PlaybackController, VolumeControl, OutputControl, EffectControl, AutoCloseable {

    private val commands = LinkedBlockingQueue<PlayerCommand>()

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _queue = MutableStateFlow(PlaybackQueue.Empty)
    override val queue: StateFlow<PlaybackQueue> = _queue.asStateFlow()

    private val _mode = MutableStateFlow(PlaybackMode.Default)
    override val mode: StateFlow<PlaybackMode> = _mode.asStateFlow()

    /**
     * 音量（docs/adr/0048）。**要求のキューを通さずに即座に見せる。**
     *
     * つまみを動かした結果が1周ぶん遅れて返ると、指の下で値が跳ねる。
     * 実際に掛けるのは再生スレッド側（[PlayerCommand.SetVolume]）。
     */
    private val _volume = MutableStateFlow(initialVolume)
    override val volume: StateFlow<PlaybackVolume> = _volume.asStateFlow()

    private val _isAdjustable = MutableStateFlow(!initialOutput.mode.isBitPerfect)
    override val isAdjustable: StateFlow<Boolean> = _isAdjustable.asStateFlow()

    // ---- 出力の選択（docs/adr/0049） ----

    private val _outputSettings = MutableStateFlow(initialOutput)
    override val outputSettings: StateFlow<OutputSettings> = _outputSettings.asStateFlow()

    /**
     * 再生まわりの知らせ（docs/adr/0073 決定3）。
     *
     * **出力の失敗（[outputError]）とは別物。** あちらは機器が開けなかったとき、
     * こちらは音源が読めなかったとき。混ぜると、どちらの話か分からなくなる。
     */
    private val _playbackNotice = MutableStateFlow<String?>(null)

    val playbackNotice: StateFlow<String?> = _playbackNotice.asStateFlow()

    /**
     * 一度だけ落とし直した曲（docs/adr/0073 決定2）。
     *
     * **同じ曲で何度も落とし直さない。** 落とし直しても駄目なら、
     * 原因はキャッシュではない（サーバか音源そのもの）。
     */
    private val refetched = AtomicReference<TrackId?>(null)

    private val _outputStatus = MutableStateFlow<OutputStatus?>(null)
    override val outputStatus: StateFlow<OutputStatus?> = _outputStatus.asStateFlow()

    private val _devices = MutableStateFlow<List<AudioDevice>>(emptyList())
    override val devices: StateFlow<List<AudioDevice>> = _devices.asStateFlow()

    private val _outputError = MutableStateFlow<String?>(null)
    override val outputError: StateFlow<String?> = _outputError.asStateFlow()

    /** いま効いている出力方式。開くときに毎回読む。 */
    private fun outputMode(): AudioOutputMode = _outputSettings.value.mode

    // ---- 効果（docs/adr/0051） ----

    private val _effects = MutableStateFlow(initialEffects)
    override val effects: StateFlow<EffectSettings> = _effects.asStateFlow()

    private val _effectsApply = MutableStateFlow(!initialOutput.mode.isBitPerfect)
    override val effectsApply: StateFlow<Boolean> = _effectsApply.asStateFlow()

    /**
     * デーモンにしておく。ウィンドウを閉じたときに [close] が呼ばれなくても、
     * プロセスの終了を妨げない。
     */
    private val thread: Thread = Thread({ loop(Engine.Idle) }, "nutplayer-audio").apply {
        isDaemon = true
        start()
    }

    /**
     * 音源を開く仕事を投げる先。
     *
     * **再生スレッドで開かない。** サーバから落とす実装では1曲に数十秒かかり、
     * その間ずっと停止も曲送りも受け付けなくなる（2026-08-12 に実測。26 秒固まった）。
     * 開くのは別スレッドに任せ、再生スレッドは待っている間も要求を捌く。
     */
    private val loader = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nutplayer-loader").apply { isDaemon = true }
    }

    /**
     * いま使っている出力のアンダーラン回数。**0 でないなら音が途切れている。**
     *
     * ストリーミングでは供給が追いつかない可能性があるので、検証で見られるようにする
     * （docs/adr/0043）。出力を開き直すまで積み上がる。
     */
    private val underruns = AtomicLong(0L)

    val underrunCount: Long get() = underruns.get()

    /**
     * **再生スレッドが WASAPI の締切に落ちた回数**（docs/adr/0050 の追記）。
     *
     * [underrunCount] では見えない。リングが潤沢でも機器側で音が途切れる。
     * 排他モードでのみ数える。
     */
    private val lateEvents = AtomicLong(0L)

    val lateEventCount: Long get() = lateEvents.get()

    /** いま開いている出力の周期（フレーム）。0 なら開いていない。 */
    private val periodFrames = AtomicLong(0L)

    val outputPeriodFrames: Long get() = periodFrames.get()

    // ---- PlaybackController ----

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        commands.put(PlayerCommand.SetQueue(tracks, startIndex))
    }

    override fun play() {
        commands.put(PlayerCommand.Play)
    }

    override fun pause() {
        commands.put(PlayerCommand.Pause)
    }

    override fun seekTo(positionMs: Long) {
        commands.put(PlayerCommand.SeekTo(positionMs))
    }

    override fun skipToNext() {
        commands.put(PlayerCommand.SkipToNext)
    }

    override fun skipToPrevious() {
        commands.put(PlayerCommand.SkipToPrevious)
    }

    override fun skipTo(index: Int) {
        commands.put(PlayerCommand.SkipTo(index))
    }

    override fun setMode(mode: PlaybackMode) {
        commands.put(PlayerCommand.SetMode(mode))
    }

    /**
     * 音量を変える。
     *
     * **ビットパーフェクトのときは受け取らない**（docs/adr/0035 決定2）。
     * 黙って無視するのではなく、[isAdjustable] を見せて画面側で押させない。
     */
    override fun setVolume(volume: PlaybackVolume) {
        if (!_isAdjustable.value) return
        _volume.value = volume
        commands.put(PlayerCommand.SetVolume(volume))
    }

    /**
     * 機器を数え直す（docs/adr/0049）。
     *
     * **再生スレッドを通さない。** 音声デバイスを開く仕事ではないので、
     * 要求のキューに並べて待たせる理由が無い。
     */
    override fun refreshDevices() {
        _devices.value = runCatching { AudioDevices.list() }.getOrElse { listOf(AudioDevice.FollowSystem) }
    }

    override fun selectOutput(settings: OutputSettings) {
        if (settings == _outputSettings.value) return
        commands.put(PlayerCommand.SetOutput(settings))
    }

    /**
     * 効果を差し替える（docs/adr/0051）。
     *
     * **鳴らしている最中でも効く。** 開き直さずに `EffectChain` を組み直すだけ。
     * BP のときは値を保持したまま掛からない（`forOutputMode` が落とす）。
     */
    override fun setEffects(settings: EffectSettings) {
        if (settings == _effects.value) return
        _effects.value = settings
        commands.put(PlayerCommand.SetEffects(settings))
    }

    override suspend fun stopAndClear() {
        commands.put(PlayerCommand.StopAndClear)
    }

    override fun close() {
        commands.put(PlayerCommand.Shutdown)
        thread.join(SHUTDOWN_TIMEOUT_MS)
    }

    // ---- 再生スレッド ----

    /**
     * 再生スレッドの状態。**不変**で、変化は新しいインスタンスの生成で表す。
     *
     * `tailrec` のループで引数として持ち回るため、このスレッドの外からは見えない。
     */
    private data class Engine(
        val source: AudioSource?,
        val output: AudioOutput?,
        val pump: AudioPump?,
        val tracks: List<Track>,
        /** 再生順。シャッフル時は並べ替えたもの。中身は [tracks] の添字。 */
        val order: List<Int>,
        /** [order] の中での位置。 */
        val orderIndex: Int,
        /**
         * 次の周の順（docs/adr/0063 決定2）。
         *
         * シャッフル＋リピート ALL のとき、**最後の曲へ移った時点で決まる。**
         * 先読みもここを見るので、開いた曲と次に来る曲が食い違わない。
         * 並びが変わったら（載せ直し・シャッフルの入切・曲へ飛ぶ）**捨てる。**
         */
        val nextOrder: List<Int>?,
        val playing: Boolean,
        /**
         * 現在の曲の先頭に対応する `output.framesPlayed`。
         *
         * デバイスは曲を跨いでも開いたままなので、`framesPlayed` は単調に増え続ける。
         * 曲の中での位置はこの差で出す。
         */
        val baseFrames: Long,
        /**
         * いまの読み出しが**音源のどのフレームから始まったか**（docs/adr/0081 決定1）。
         *
         * 曲の頭からなら 0、シークしたならその行き先。
         * `pump.framesRead` と足せば音源の中での位置になる。
         *
         * **[baseFrames] とは別物。** あちらはデバイス側（`framesPlayed`）の起点で、
         * 位置の表示と曲の繋ぎ目に使う。こちらは音源側で、鳴り終わりの検算にだけ使う。
         */
        val readOrigin: Long,
        val lastPublishNanos: Long,
        /** 開いている最中の音源。**待っている間も要求を捌く**ための入れ物。 */
        val opening: Opening?,
        /** 先に開いておいた次の曲（docs/adr/0044）。 */
        val prefetch: Prefetch?,
        /**
         * 次の曲へ移ったが、**まだ鳴っている前の曲**（docs/adr/0045）。
         *
         * 溜まりを残して繋ぐ間は、聴こえているのはこちら。
         * 境目は [baseFrames]（新しい曲が鳴り始めるフレーム）。
         */
        val tail: Tail?,
    ) {
        val trackIndex: Int get() = order.getOrElse(orderIndex) { -1 }
        val track: Track? get() = tracks.getOrNull(trackIndex)

        companion object {
            val Idle = Engine(
                source = null,
                output = null,
                pump = null,
                tracks = emptyList(),
                order = emptyList(),
                orderIndex = 0,
                nextOrder = null,
                playing = false,
                baseFrames = 0L,
                readOrigin = 0L,
                lastPublishNanos = 0L,
                opening = null,
                prefetch = null,
                tail = null,
            )
        }
    }

    /**
     * 繋いでいる間、**まだ鳴っている前の曲**（docs/adr/0045）。
     *
     * 曲名も再生位置もこちらを出す。切り替えるのは音が実際に変わったとき。
     */
    private data class Tail(
        val track: Track,
        val trackIndex: Int,
        /** 前の曲の起点。位置の表示に使う。 */
        val baseFrames: Long,
    )

    /** 別スレッドで開いている最中の音源。 */
    private data class Opening(
        val track: Track,
        val future: Future<AudioSource?>,
        /** 開き終わったら鳴らし始めるか。待っている間に一時停止されたら false になる。 */
        val playWhenReady: Boolean,
        /**
         * 繋ぐ相手。**非 null なら溜まりを残す**（docs/adr/0044 決定3）。
         *
         * 曲が最後まで流れて次へ移るときだけ入る。捨てると
         * **前の曲の末尾（リングバッファぶん、最大 500ms）が切れる。**
         * 曲送りや別のアルバムの再生では null ＝ すぐ切り替える方が操作に見合う。
         */
        val tail: Tail?,
    ) {
        val keepTail: Boolean get() = tail != null
    }

    /**
     * 先に開いておいた次の曲（docs/adr/0044）。
     *
     * [orderIndex] で照合する。順序が作り直されたり別の曲へ飛んだりしたら捨てる。
     */
    private data class Prefetch(
        val orderIndex: Int,
        val track: Track,
        val future: Future<AudioSource?>,
    )

    private tailrec fun loop(engine: Engine) {
        val command = commands.poll()
        if (command == PlayerCommand.Shutdown) {
            release(engine)
            loader.shutdownNow()
            publishIdle()
            return
        }

        val afterCommand = if (command == null) engine else handle(engine, command)
        val afterOpen = completeOpeningIfDone(afterCommand)

        val advanced = when {
            afterOpen.opening != null -> {
                // 開き終わるのを待つ。**ここで要求を捌き続ける**のが要点。
                Thread.sleep(PARK_MS)
                afterOpen
            }

            afterOpen.playing -> advance(afterOpen)
            else -> {
                // 止まっているときは要求を待つ。回し続けても得るものが無い。
                Thread.sleep(PARK_MS)
                afterOpen
            }
        }

        loop(publish(startPrefetchIfIdle(advanced)))
    }

    private fun handle(engine: Engine, command: PlayerCommand): Engine = when (command) {
        is PlayerCommand.SetQueue -> startQueue(engine, command.tracks, command.startIndex)
        PlayerCommand.Play -> when {
            engine.opening != null -> engine.copy(opening = engine.opening.copy(playWhenReady = true))
            engine.track == null -> engine
            else -> engine.copy(playing = true)
        }

        PlayerCommand.Pause -> when {
            engine.opening != null -> engine.copy(opening = engine.opening.copy(playWhenReady = false))
            else -> engine.copy(playing = false)
        }
        is PlayerCommand.SeekTo -> seek(engine, command.positionMs)
        PlayerCommand.SkipToNext -> moveTo(engine, engine.orderIndex + 1, wrap = true)
        PlayerCommand.SkipToPrevious -> moveTo(engine, engine.orderIndex - 1, wrap = true)
        is PlayerCommand.SkipTo -> skipTo(engine, command.index)
        is PlayerCommand.SetMode -> changeMode(engine, command.mode)
        is PlayerCommand.SetVolume -> {
            engine.output?.setVolume(command.volume.forOutputMode(outputMode()))
            engine
        }

        is PlayerCommand.SetOutput -> changeOutput(engine, command.settings)

        is PlayerCommand.SetEffects -> {
            /*
             * **フィルタの記憶は捨てない。** 係数を差し替えるだけなので、
             * 鳴っている音の途中で段差が出ない。
             */
            engine.pump?.configure(command.settings, outputMode())
            engine
        }

        PlayerCommand.StopAndClear -> {
            release(engine)
            publishIdle()
            Engine.Idle
        }

        PlayerCommand.Shutdown -> engine // loop 側で処理済み
    }

    private fun startQueue(engine: Engine, tracks: List<Track>, startIndex: Int): Engine {
        // 並びごと変わる。先読みは当てにならないので捨てる。
        discardPrefetch(engine.prefetch)
        val released = releaseSource(engine).copy(prefetch = null)
        if (tracks.isEmpty()) {
            release(released)
            publishIdle()
            return Engine.Idle
        }

        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val order = buildOrder(tracks.size, safeIndex, _mode.value.shuffleEnabled)

        _queue.value = PlaybackQueue(tracks = tracks, currentIndex = safeIndex)

        return openTrack(
            // 並びごと変わったので、決めてあった次の周は捨てる（docs/adr/0063）。
            engine = released.copy(tracks = tracks, order = order, orderIndex = 0, nextOrder = null),
            playAfterOpen = true,
        )
    }

    /** 再生順の組み立て（docs/adr/0019・0063）。**端末なしで確かめられるよう切り出してある。** */
    private val orders = PlaybackOrder(random)

    private fun buildOrder(size: Int, startIndex: Int, shuffle: Boolean): List<Int> =
        orders.startingAt(size, startIndex, shuffle)

    /**
     * 次の周の順を先に決めておく（docs/adr/0063 決定2）。
     *
     * **一周した瞬間ではなく、最後の曲へ移った時点で決める。**
     * 一周の瞬間に決めると、[startPrefetchIfIdle] が先に開いた曲と
     * 実際に次へ来る曲が食い違い、**周の切れ目だけ曲間が空く**（ADR-0044 が消した待ち）。
     *
     * **一度だけ決める。** 決めた後に何度呼んでも同じ列を返す。
     * 先読みの時点と移る時点で別の列を作ると、この仕掛けの目的をそのまま外す。
     */
    private fun withNextPass(engine: Engine): Engine {
        if (engine.nextOrder != null) return engine
        if (!_mode.value.shuffleEnabled || _mode.value.repeat != RepeatMode.ALL) return engine
        if (engine.order.size <= 1 || engine.orderIndex != engine.order.lastIndex) return engine

        return engine.copy(nextOrder = orders.nextPass(engine.tracks.size, engine.trackIndex))
    }

    /** 一周したので次の周へ移る（docs/adr/0063 決定1）。**開き直しは呼び出し側が行う。** */
    private fun startNextPass(engine: Engine): Engine {
        val prepared = withNextPass(engine)
        val next = prepared.nextOrder ?: return prepared
        return prepared.copy(order = next, nextOrder = null)
    }

    /**
     * キューの [index] 曲目へ飛ぶ（docs/adr/0062 決定5）。
     *
     * **[moveTo] を使わない。** あちらが動かすのは再生順の中の位置で、
     * ここで渡ってくるのは並びの中の位置。シャッフル中は別物になる。
     *
     * 順序は [buildOrder] で組み直す。シャッフルの入り切り（[changeMode]）と同じ扱いで、
     * **選んだ曲が先頭に来て、残りが後ろに並ぶ。**
     *
     * 同じ曲を押したときも開き直す。先頭から鳴り始めるのは、
     * 一覧の曲行を押したときと同じ結果なので驚きが無い。
     */
    private fun skipTo(engine: Engine, index: Int): Engine {
        if (index !in engine.tracks.indices) return engine

        // 並びが変わる。先読みは当てにならないので捨てる。
        discardPrefetch(engine.prefetch)
        val order = buildOrder(engine.tracks.size, index, _mode.value.shuffleEnabled)

        return openTrack(
            engine = releaseSource(engine)
                .copy(order = order, orderIndex = 0, prefetch = null, nextOrder = null),
            playAfterOpen = true,
        )
    }

    private fun changeMode(engine: Engine, mode: PlaybackMode): Engine {
        val previous = _mode.value
        _mode.value = mode
        if (previous.shuffleEnabled == mode.shuffleEnabled || engine.tracks.isEmpty()) {
            return engine
        }
        // シャッフルの入り切りで順序を作り直す。**いま鳴っている曲は動かさない。**
        // 次に来る曲は変わるので、先読みは捨てる。
        discardPrefetch(engine.prefetch)
        val order = buildOrder(engine.tracks.size, engine.trackIndex, mode.shuffleEnabled)
        return engine.copy(order = order, orderIndex = 0, prefetch = null, nextOrder = null)
    }

    /**
     * 指定位置の曲を**開き始める**。開き終わるのは後のループ。
     *
     * 先に開いてあれば（[Prefetch]）それを使う。**ここが曲間の待ちを消している。**
     *
     * 開けなければ [PlaybackState.Failed] を出して止まる。
     */
    private fun openTrack(engine: Engine, playAfterOpen: Boolean, tail: Tail? = null): Engine {
        val track = engine.track ?: return engine

        /*
         * **繋ぐときは何も知らせない。** 音は途切れておらず、聴こえているのは前の曲。
         * ここで曲名を変えると、聴こえるより最大 500ms 早く変わる（docs/adr/0045）。
         */
        if (tail == null) {
            _queue.value = PlaybackQueue(tracks = engine.tracks, currentIndex = engine.trackIndex)
            _state.value = PlaybackState.Buffering(track, positionMs = 0L)
        }

        // 前の読み込みが残っていれば捨てる。曲送りを連打しても溜まらない。
        engine.opening?.future?.cancel(true)

        val ready = engine.prefetch?.takeIf { it.orderIndex == engine.orderIndex }
        if (ready == null) discardPrefetch(engine.prefetch)

        return engine.copy(
            playing = false,
            prefetch = null,
            opening = Opening(
                track = track,
                future = ready?.future ?: loader.submit<AudioSource?> { sources.open(track) },
                playWhenReady = playAfterOpen,
                tail = tail,
            ),
        )
    }

    /**
     * 次の曲を先に開いておく（docs/adr/0044）。
     *
     * **鳴っている間だけ**始める。止まっているときに始めると、聴くか分からない曲の
     * ために回線と接続を掴み続けることになる。
     *
     * いま開いている最中なら見送る。読み込み用スレッドは1本なので、
     * **先読みが割り込むと本命の曲が待たされる。**
     */
    private fun startPrefetchIfIdle(engine: Engine): Engine {
        if (!engine.playing || engine.opening != null || engine.prefetch != null) return engine
        if (_mode.value.repeat == RepeatMode.ONE) return engine // 次も同じ曲

        // **先に次の周を決めてから開く**（docs/adr/0063 決定2）。
        // 開いてから決めると、開いた曲と次に来る曲が食い違う。
        val prepared = withNextPass(engine)
        val nextOrderIndex = nextOrderIndexOf(prepared) ?: return prepared

        // 末尾から回り込むなら、見るのは次の周の順。
        val order = if (nextOrderIndex == 0) prepared.nextOrder ?: prepared.order else prepared.order
        val track = prepared.tracks.getOrNull(order.getOrElse(nextOrderIndex) { -1 }) ?: return prepared

        return prepared.copy(
            prefetch = Prefetch(
                orderIndex = nextOrderIndex,
                track = track,
                future = loader.submit<AudioSource?> { sources.open(track) },
            ),
        )
    }

    /**
     * 次に鳴る曲の位置。無ければ null。
     *
     * **末尾では先頭へ回り込む。** 自動で送るのは [RepeatMode.ALL] のときだけだが、
     * `skipToNext` は繰り返しの設定に関わらず回り込むため（[moveTo] の `wrap`）。
     */
    private fun nextOrderIndexOf(engine: Engine): Int? {
        if (engine.order.size <= 1) return null
        return (engine.orderIndex + 1) % engine.order.size
    }

    /**
     * 使わない先読みを片付ける。
     *
     * **再生スレッドで待たない。** すでに走り始めていたら取り消せないので、
     * 開き終わったものを閉じる仕事も読み込み用スレッドへ回す。
     */
    private fun discardPrefetch(prefetch: Prefetch?) {
        if (prefetch == null) return
        if (prefetch.future.cancel(false)) return // まだ始まっていなかった

        runCatching {
            loader.execute { runCatching { prefetch.future.get() }.getOrNull()?.close() }
        }
    }

    /** 開き終わっていれば取り込む。まだなら何もしない。 */
    private fun completeOpeningIfDone(engine: Engine): Engine {
        val opening = engine.opening ?: return engine
        if (!opening.future.isDone) return engine

        val source = runCatching { opening.future.get() }.getOrNull()
        if (source == null) {
            _state.value = PlaybackState.Failed(
                track = opening.track,
                error = AppError.NotFound(opening.track.relativePath ?: opening.track.title),
            )
            return engine.copy(opening = null, playing = false)
        }

        val output = reuseOrOpenOutput(engine.output, source, keepTail = opening.keepTail)
        if (output == null) {
            source.close()
            _state.value = PlaybackState.Failed(
                track = opening.track,
                error = AppError.Unexpected("音声デバイスを開けません"),
            )
            return engine.copy(opening = null, playing = false)
        }

        val pump = AudioPump(source, output).apply { configure(_effects.value, outputMode()) }

        /*
         * 末尾を残したときは、**まだ鳴っていないぶんだけ起点を後ろへずらす。**
         * ずらさないと、前の曲の残りが鳴っている間じゅう新しい曲の位置が進んで見える。
         */
        val pending = if (opening.keepTail && engine.output === output) output.pendingFrames else 0

        return engine.copy(
            source = source,
            output = output,
            pump = pump,
            playing = opening.playWhenReady,
            baseFrames = output.framesPlayed + pending,
            // 開いたばかりの音源。**頭から読む**（docs/adr/0081 決定1）。
            readOrigin = 0L,
            lastPublishNanos = 0L,
            opening = null,
            // 溜まりが無ければ繋ぎ目は無い。すぐ新しい曲として出す。
            tail = opening.tail?.takeIf { pending > 0 },
        )
    }

    /**
     * デバイスを使い回せるなら使い回す。
     *
     * **形式が変われば開き直す。** 実ライブラリは 44.1 / 48 / 88.2 / 96 kHz が混在し、
     * アルバムを跨ぐとレートは実際に変わる（docs/07-audio-dsp.md §8）。
     * 開き直すと曲間に僅かな間が空くが、勝手に変換されるよりよい。
     *
     * [keepTail] が true なら**溜まっているものを捨てない**。曲が最後まで流れて
     * 次へ移る場合で、捨てると前の曲の末尾が切れる（docs/adr/0044）。
     */
    private fun reuseOrOpenOutput(
        existing: AudioOutput?,
        source: AudioSource,
        keepTail: Boolean,
    ): AudioOutput? {
        if (existing != null &&
            existing.sampleRateHz == source.sampleRateHz &&
            existing.channelCount == source.channelCount
        ) {
            if (!keepTail) existing.flush()
            return existing
        }

        // 形式が変わって開き直す。**末尾を残すなら鳴らし切ってから閉じる。**
        // 閉じるだけだと、レートが変わるアルバムの継ぎ目で毎回末尾が切れる。
        if (keepTail) existing?.drain()
        existing?.close()

        // 音量の掛け直しと [outputStatus] の更新は openOutput が持つ。
        return openOutput(source, _outputSettings.value)
    }

    /**
     * 出す機器と方式を変える（docs/adr/0049）。
     *
     * 鳴っていなければ設定を置くだけ。鳴っていれば**位置を保ったまま開き直す。**
     *
     * **開けなかったら元へ戻す。** 排他モードは機器が形式を扱えなければ失敗する
     * （docs/adr/0035 決定4）ので、黙って共有へ落ちるのではなく、
     * 戻したうえで理由を出す。「ビットパーフェクトのつもりが実は違った」を作らない。
     */
    private fun changeOutput(engine: Engine, settings: OutputSettings): Engine {
        val previous = _outputSettings.value
        applyOutputSettings(settings)

        val source = engine.source
        val output = engine.output
        if (source == null || output == null) {
            // まだ何も開いていない。次に開くときに効く。
            _outputError.value = null
            return engine
        }

        val playedFrames = (output.framesPlayed - engine.baseFrames).coerceAtLeast(0L)
        output.close()

        val opened = openOutput(source, settings)
        if (opened != null) {
            _outputError.value = null
            return resume(engine, source, opened, playedFrames)
        }

        // 開けなかった。元の設定へ戻して開き直す。
        applyOutputSettings(previous)
        _outputError.value = "${describe(settings)}で開けませんでした（${describe(previous)}に戻しました）"

        val restored = openOutput(source, previous)
        if (restored == null) {
            _state.value = PlaybackState.Failed(
                track = engine.track ?: return engine.copy(output = null, pump = null, playing = false),
                error = AppError.Unexpected("音声デバイスを開けません"),
            )
            _outputStatus.value = null
            return engine.copy(output = null, pump = null, playing = false)
        }
        return resume(engine, source, restored, playedFrames)
    }

    /** 開き直した出力へ、元の位置から書き直す。 */
    private fun resume(
        engine: Engine,
        source: AudioSource,
        output: AudioOutput,
        playedFrames: Long,
    ): Engine {
        val target = playedFrames.coerceAtMost(maxOf(source.totalFrames - 1, 0L))
        source.seekToFrame(target)

        val pump = AudioPump(source, output).apply { configure(_effects.value, outputMode()) }
        return engine.copy(
            output = output,
            pump = pump,
            // 新しいデバイスの framesPlayed は 0 から始まる。起点を置き直す。
            baseFrames = output.framesPlayed - target,
            // 新しい [AudioPump] は 0 から数え直す。**読み始めた先を控える**（docs/adr/0081）。
            readOrigin = target,
            lastPublishNanos = 0L,
            tail = null,
        )
    }

    /**
     * 選択を反映する。
     *
     * 保持している音量はそのまま。**BP へ移っても値を書き換えない**（docs/adr/0048 決定5）。
     * 掛けるときに [PlaybackVolume.forOutputMode] が落とすので、
     * 共有へ戻したときに元の音量が返ってくる。
     */
    private fun applyOutputSettings(settings: OutputSettings) {
        _outputSettings.value = settings
        _isAdjustable.value = !settings.mode.isBitPerfect
        _effectsApply.value = !settings.mode.isBitPerfect
    }

    /** 開けなかったときの理由に混ぜる文言。**経路と BP を分けて言う**（docs/adr/0052）。 */
    private fun describe(settings: OutputSettings): String {
        val transport = OutputTransport.of(settings.mode).label
        return if (settings.mode.isBitPerfect) {
            "$transport（ビットパーフェクト）"
        } else {
            transport
        }
    }

    /** 実際に開き、開けた形を [outputStatus] へ流す。 */
    private fun openOutput(source: AudioSource, settings: OutputSettings): AudioOutput? {
        val opened = WasapiAudioOutput.open(
            sampleRateHz = source.sampleRateHz,
            channelCount = source.channelCount,
            mode = settings.mode,
            deviceId = settings.deviceId,
        )
        _outputStatus.value = opened?.let(OutputStatus::of)
        opened?.setVolume(_volume.value.forOutputMode(settings.mode))
        return opened
    }

    private fun seek(engine: Engine, positionMs: Long): Engine {
        val source = engine.source ?: return engine
        val output = engine.output ?: return engine

        val target = (positionMs.coerceAtLeast(0L) * source.sampleRateHz / 1000L)
            .coerceAtMost(maxOf(source.totalFrames - 1, 0L))

        if (!source.seekToFrame(target)) return engine

        // **溜まっているものを捨てる。** 捨てないとシーク前の音がバッファぶん流れる。
        output.flush()
        engine.pump?.reset()

        // 前の曲の末尾もここで消えた。繋ぎ目は無くなる。
        // `pump.reset()` が framesRead を 0 へ戻したので、読み始めた先を控える（docs/adr/0081）。
        return engine.copy(
            baseFrames = output.framesPlayed - target,
            readOrigin = target,
            lastPublishNanos = 0L,
            tail = null,
        )
    }

    private fun moveTo(engine: Engine, orderIndex: Int, wrap: Boolean, keepTail: Boolean = false): Engine {
        if (engine.order.isEmpty()) return engine

        val resolved = when {
            orderIndex in engine.order.indices -> orderIndex
            !wrap -> return stopAtEnd(engine)
            else -> (orderIndex + engine.order.size) % engine.order.size
        }

        // 位置を動かす前に、いま鳴っている曲を控えておく。
        val tail = if (keepTail) {
            engine.track?.let { Tail(it, engine.trackIndex, engine.baseFrames) }
        } else {
            null
        }

        /*
         * 一周した。次の周の順へ差し替える（docs/adr/0063 決定1・決定4）。
         *
         * **末尾を1つ越えたときだけ。** `skipToPrevious` は先頭から末尾へ回り込むが、
         * あれは前の周へ戻っているので組み直さない。
         *
         * **控えた後に差し替える。** 先に差し替えると `orderIndex` が指す先が変わり、
         * [Tail] に別の曲が入る。
         */
        val passed = if (orderIndex == engine.order.size) startNextPass(engine) else engine

        val released = releaseSource(passed)
        return openTrack(
            engine = released.copy(orderIndex = resolved),
            playAfterOpen = true,
            tail = tail,
        )
    }

    private fun stopAtEnd(engine: Engine): Engine {
        engine.output?.drain()
        discardPrefetch(engine.prefetch)
        val released = releaseSource(engine).copy(prefetch = null)
        _state.value = PlaybackState.Paused(
            track = engine.track ?: return released.copy(playing = false),
            positionMs = (engine.track?.durationSeconds?.times(1000))?.toLong() ?: 0L,
        )
        return released.copy(playing = false)
    }

    private fun advance(engine: Engine): Engine {
        val pump = engine.pump ?: return engine.copy(playing = false)

        return when (pump.step()) {
            is AudioPump.Step.Wrote -> engine
            AudioPump.Step.OutputFull -> {
                Thread.sleep(AudioPump.IDLE_WAIT_MS)
                engine
            }

            AudioPump.Step.EndOfSource -> onSourceFinished(engine)
        }
    }

    /**
     * 1曲流し終えたときの遷移。モードによって次が変わる（docs/adr/0019）。
     *
     * **「読めなくなった」と「鳴り終わった」をここで分ける**（docs/adr/0073 決定1）。
     * 測り方は docs/adr/0081 決定1 で入れ替えた。
     */
    private fun onSourceFinished(engine: Engine): Engine {
        val track = engine.track

        // **音源から読めたフレームで測る。** 理由は [ReadTally]（docs/adr/0081 決定1）。
        val tally = ReadTally(
            framesRead = engine.pump?.framesRead ?: 0L,
            totalFrames = engine.source?.totalFrames ?: 0L,
            readOrigin = engine.readOrigin,
        )

        if (track == null || !tally.isTooShort()) {
            _playbackNotice.value = null
            return advanceAfterFinish(engine)
        }

        Log.warn("CACHE [track=${track.id.value}, $tally しか読めなかった]")

        // **2度目は落とし直さない**（docs/adr/0073 決定2）。
        if (refetched.get() == track.id) {
            Log.error("CACHE [track=${track.id.value}, 落とし直しても直らなかった]")
            _playbackNotice.value = "音源を読み取れませんでした。取り直しても直りません。"
            return advanceAfterFinish(engine)
        }

        /*
         * **先に音源を閉じてから捨てる。** Windows は開いたままのファイルを
         * 消せないので、閉じる前に捨てると消えないまま同じものを読み直す。
         */
        val released = releaseSource(engine)
        val discarded = discardCache(track.id)
        Log.warn("CACHE [track=${track.id.value}, discarded=$discarded]")

        /*
         * **捨てるものが無かったなら鳴らし直さない**（docs/adr/0081 決定2）。
         *
         * 手元のファイルを開いた単発再生には捨てる対象が無く、`discardCache` は
         * 常に false を返す。同じものをもう一度読んでも結果は変わらないので、
         * **鳴らし直すと短い音源が 2 回鳴るだけ**になる。
         * 「取り直しています」とも言わない。取り直していないので（決定3）。
         */
        if (!discarded) {
            _playbackNotice.value = "音源を最後まで読み取れませんでした。"
            return advanceAfterFinish(released)
        }

        refetched.set(track.id)
        _playbackNotice.value = "音源を読み取れませんでした。取り直しています。"

        // 同じ並び位置へ入り直す。揃ったものが無いので落としながら鳴らす経路になる。
        return moveTo(released, released.orderIndex, wrap = false)
    }

    private fun advanceAfterFinish(engine: Engine): Engine = when (_mode.value.repeat) {
        /*
         * **音源を手放した後から呼ばれることがある**（docs/adr/0081 決定2 の分岐）。
         * そのときは開き直す。シークで済ませると `pump` が null のまま進み、
         * 次の [advance] が黙って再生を止める。
         */
        RepeatMode.ONE -> if (engine.source == null || engine.pump == null) {
            moveTo(engine, engine.orderIndex, wrap = false)
        } else {
            engine.output?.flush()
            engine.source.seekToFrame(0L)
            engine.pump.reset()
            engine.copy(baseFrames = engine.output?.framesPlayed ?: 0L, readOrigin = 0L)
        }

        // **溜まっている末尾を残して繋ぐ。** 捨てると曲の終わりが切れる（docs/adr/0044）。
        RepeatMode.ALL -> moveTo(engine, engine.orderIndex + 1, wrap = true, keepTail = true)
        RepeatMode.OFF -> moveTo(engine, engine.orderIndex + 1, wrap = false, keepTail = true)
    }

    private fun releaseSource(engine: Engine): Engine {
        engine.opening?.future?.cancel(true)
        engine.source?.close()
        return engine.copy(source = null, pump = null, opening = null, tail = null)
    }

    /**
     * 音源とデバイスを手放す。**読み込み用スレッドは畳まない。**
     *
     * `stopAndClear` からも呼ばれるので、ここで畳むと次の再生で
     * `RejectedExecutionException` になる（2026-08-12 に踏んだ）。
     * 畳むのはプロセスを終えるときだけ。
     */
    private fun release(engine: Engine) {
        engine.opening?.future?.cancel(true)
        discardPrefetch(engine.prefetch)
        engine.source?.close()
        engine.output?.close()
        _outputStatus.value = null
    }

    /**
     * 状態を流す。**位置は間引く。**
     *
     * 1周は約 23ms なので、そのまま流すと毎秒 40 回以上の再コンポーズになる。
     * 秒より細かい表示はしないので [POSITION_INTERVAL_NANOS] で足りる
     * （docs/adr/0029 と同じ考え方）。
     */
    private fun publish(engine: Engine): Engine {
        // 読み込み中は Buffering を出したままにする。位置で上書きしない。
        if (engine.opening != null) return engine

        val track = engine.track ?: return engine
        val output = engine.output ?: return engine

        /*
         * **音が実際に変わったときに、初めて曲が変わったことにする**（docs/adr/0045）。
         *
         * 繋いでいる間は前の曲がまだ鳴っている。ここは間引きの前に見る。
         * 後ろに置くと、切り替えが最大 200ms 遅れる。
         */
        val crossed = engine.tail != null && output.framesPlayed >= engine.baseFrames
        if (crossed) {
            _queue.value = PlaybackQueue(tracks = engine.tracks, currentIndex = engine.trackIndex)
        }
        val current = if (crossed) engine.copy(tail = null) else engine

        val now = System.nanoTime()
        if (now - current.lastPublishNanos < POSITION_INTERVAL_NANOS) return current

        // 繋いでいる間は前の曲の名前と位置を出す。
        val shownTrack = current.tail?.track ?: track
        val shownBase = current.tail?.baseFrames ?: current.baseFrames

        val played = (output.framesPlayed - shownBase).coerceAtLeast(0L)
        val positionMs = played * 1000L / output.sampleRateHz
        underruns.set(output.underrunCount)
        (output as? WasapiAudioOutput)?.let {
            lateEvents.set(it.lateEventCount)
            periodFrames.set(it.bufferFrames.toLong())
        }

        _state.value = if (current.playing) {
            PlaybackState.Playing(shownTrack, positionMs)
        } else {
            PlaybackState.Paused(shownTrack, positionMs)
        }
        return current.copy(lastPublishNanos = now)
    }

    private fun publishIdle() {
        _state.value = PlaybackState.Idle
        _queue.value = PlaybackQueue.Empty
    }

    private companion object {

        /** 停止中に要求を待つ間隔。 */
        const val PARK_MS = 10L

        /** 位置を流す間隔。200ms なら秒表示は滑らかに見える。 */
        const val POSITION_INTERVAL_NANOS = 200_000_000L

        const val SHUTDOWN_TIMEOUT_MS = 2_000L
    }
}
