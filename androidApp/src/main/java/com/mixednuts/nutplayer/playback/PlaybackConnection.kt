package com.mixednuts.nutplayer.playback

import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.repository.PlaybackModeRepository
import com.mixednuts.nutplayer.domain.result.AppError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI と PlaybackService の橋渡し。MediaController を保持し状態を StateFlow で流す。
 *
 * MediaController の生成と操作は**メインスレッド必須**。呼び出し側に強制させず、
 * このクラスが内部で保証する。
 */
@UnstableApi
@Singleton
class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaItemFactory: MediaItemFactory,
    private val modeRepository: PlaybackModeRepository,
    private val modeMapper: PlaybackModeMapper,
    @ApplicationScope private val scope: CoroutineScope,
) : PlaybackController {

    private val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = playbackState.asStateFlow()

    private val playbackQueue = MutableStateFlow(PlaybackQueue.Empty)
    override val queue: StateFlow<PlaybackQueue> = playbackQueue.asStateFlow()

    private val playbackMode = MutableStateFlow(PlaybackMode.Default)
    override val mode: StateFlow<PlaybackMode> = playbackMode.asStateFlow()

    /** MediaController は非同期生成のため、初回アクセスで待ち合わせる。 */
    private val controllerDeferred = CompletableDeferred<MediaController>()
    private val connectMutex = Mutex()

    init {
        // モードボタンは再生していないときも出るので、接続を待たずに保存値を出す。
        // 接続後は publish() が player の実値で上書きする。
        scope.launch { playbackMode.value = modeRepository.observe().first() }
        scope.launch { pollPositionWhilePlaying() }
    }

    /**
     * 再生中だけ位置を読み直す（docs/adr/0029）。
     *
     * **Media3 には「位置が進んだ」というイベントが無い。** `onEvents` が来るのは
     * 再生／一時停止・シーク・曲送りといった離散的な変化のときだけなので、
     * これが無いとシークバーがその場に留まる。
     *
     * **購読するのは「再生中か」の真偽値だけ。** 状態そのものを購読すると、
     * [publish] が状態を書き換えるたびにループが再起動して自分の仕事を打ち切り続ける。
     */
    private suspend fun pollPositionWhilePlaying() {
        playbackState
            .map { it is PlaybackState.Playing }
            .distinctUntilChanged()
            .collectLatest { playing ->
                if (!playing) return@collectLatest
                while (true) {
                    delay(POSITION_POLL_MS)
                    // 再生中ということは接続済み。ここで待たされることはない。
                    withContext(Dispatchers.Main) { publish(controller()) }
                }
            }
    }

    private suspend fun controller(): MediaController {
        if (!controllerDeferred.isCompleted) {
            connectMutex.withLock {
                if (!controllerDeferred.isCompleted) connect()
            }
        }
        return controllerDeferred.await()
    }

    private suspend fun connect() = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                val controller = future.get()
                // 保存済みのモードを player へ流し込んでから listener を付ける。
                // 先に付けると、既定値のままの publish() が保存値を上書きしてしまう。
                applyMode(controller, playbackMode.value)
                controller.addListener(PlayerObserver(controller))
                controllerDeferred.complete(controller)
            },
            MoreExecutors.directExecutor(),
        )
    }

    override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
        val items = mediaItemFactory.create(tracks)
        val controller = controller()
        withContext(Dispatchers.Main) {
            controller.setMediaItems(items, startIndex, /* startPositionMs = */ 0L)
            controller.prepare()
            controller.play()
        }
        playbackQueue.value = PlaybackQueue(tracks, startIndex)
    }

    override fun play() = onMain { it.play() }

    override fun pause() = onMain { it.pause() }

    override fun seekTo(positionMs: Long) = onMain { it.seekTo(positionMs) }

    override fun skipToNext() = onMain { it.seekToNextMediaItem() }

    override fun skipToPrevious() = onMain { it.seekToPreviousMediaItem() }

    /**
     * キューの [index] 曲目へ飛ぶ（docs/adr/0062 決定5）。
     *
     * **画面はまだ無い**（キューの一覧は Windows 版だけ）。契約に穴を開けたまま
     * 片方だけ動く状態にしないために実装してある。
     *
     * 範囲外は無視する。`seekTo` は範囲外で例外を投げる。
     */
    override fun skipTo(index: Int) {
        if (index !in playbackQueue.value.tracks.indices) return
        onMain { it.seekTo(index, /* positionMs = */ 0L) }
    }

    override fun setMode(mode: PlaybackMode) {
        // サービスが未接続でもボタンの表示は即時に変える。
        // 接続後は publish() が player から読み戻すので、値は最終的に一致する。
        playbackMode.value = mode
        scope.launch { modeRepository.save(mode) }
        onMain { applyMode(it, mode) }
    }

    private fun applyMode(controller: MediaController, mode: PlaybackMode) {
        controller.shuffleModeEnabled = mode.shuffleEnabled
        controller.repeatMode = modeMapper.toMedia3(mode.repeat)
    }

    override suspend fun stopAndClear() {
        val controller = controller()
        withContext(Dispatchers.Main) {
            controller.stop()
            controller.clearMediaItems()
        }
        playbackQueue.value = PlaybackQueue.Empty
        playbackState.value = PlaybackState.Idle
    }

    private fun onMain(action: (MediaController) -> Unit) {
        scope.launch { withContext(Dispatchers.Main) { action(controller()) } }
    }

    /** キューは domain の Track を保持しているので、MediaItem から引き当てる。 */
    private fun trackOf(item: MediaItem?): Track? {
        val id = item?.mediaId?.toLongOrNull() ?: return null
        return playbackQueue.value.tracks.firstOrNull { it.id.value == id }
    }

    /**
     * player の現在値を [PlaybackState] へ写す。**メインスレッドから呼ぶこと。**
     *
     * 観測（[PlayerObserver]）と位置の周期取得（[pollPositionWhilePlaying]）の
     * 両方から呼ぶため、内側のクラスには置かない。同じ組み立てを2箇所に書かない。
     */
    private fun publish(controller: MediaController) {
        val track = trackOf(controller.currentMediaItem)
        val position = controller.currentPosition
        playbackState.value = when {
            track == null -> PlaybackState.Idle
            controller.playbackState == Player.STATE_BUFFERING ->
                PlaybackState.Buffering(track, position)
            controller.isPlaying -> PlaybackState.Playing(track, position)
            controller.playbackState == Player.STATE_ENDED -> PlaybackState.Idle
            else -> PlaybackState.Paused(track, position)
        }
        val index = controller.currentMediaItemIndex
        val current = playbackQueue.value
        if (current.tracks.isNotEmpty() && index != current.currentIndex) {
            playbackQueue.value = current.copy(currentIndex = index)
        }

        // 通知・Bluetooth・Android Auto からの変更もここで拾う（docs/adr/0019 決定3）。
        // 位置の周期取得からも呼ばれるので、**変わったときだけ**保存する。
        val fromPlayer = modeMapper.toDomain(
            shuffleEnabled = controller.shuffleModeEnabled,
            repeatMode = controller.repeatMode,
        )
        if (fromPlayer != playbackMode.value) {
            playbackMode.value = fromPlayer
            scope.launch { modeRepository.save(fromPlayer) }
        }
    }

    private inner class PlayerObserver(
        private val controller: MediaController,
    ) : Player.Listener {

        override fun onEvents(player: Player, events: Player.Events) {
            publish(controller)
        }

        override fun onPlayerError(error: PlaybackException) {
            playbackState.value = PlaybackState.Failed(
                track = trackOf(controller.currentMediaItem),
                error = AppError.Network(error.errorCodeName),
            )
        }
    }

    private companion object {
        /**
         * 位置を読み直す間隔。
         *
         * これ以上細かくしてもシークバーの見た目は変わらず、更新回数だけ増える
         * （docs/adr/0029 決定2）。
         */
        const val POSITION_POLL_MS = 500L
    }
}
