package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.desktop.audio.DesktopPlayer
import com.mixednuts.nutplayer.desktop.audio.HttpAudioSourceFactory
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.audio.OutputTransport
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.stream.CacheCipher
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.PlayAlbumUseCase
import com.mixednuts.nutplayer.remote.StreamUrls
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.mapper.TrackDomainMapper
import com.mixednuts.nutplayer.repository.ServerLibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize
import kotlin.random.Random

/**
 * **サーバから落としながら鳴らす**ところまでを通しで確かめる（docs/adr/0043）。
 *
 * ```
 * ./gradlew :desktopApp:probeStreaming [-Palbum=<albumId>]
 * ```
 *
 * 保存済みのセッションを使う（先に `probeServer` でログインしておく）。
 *
 * 画面と同じ経路を通す。**合成クリックで画面を触る検証はしない**
 * （docs/adr/0040 決定8）。
 *
 * 見たいのは3つ。
 *
 * 1. **鳴り出すまでの秒数。** 落とし切ってから鳴らす形では 25 秒かかっていた
 * 2. **アンダーランが出ないこと。** 供給が追い越されれば音が途切れる
 * 3. **シークが待たされないこと。** 未取得の位置へ飛べるかどうか
 *
 * 冷えた状態を測るため、**対象アルバムのキャッシュは毎回捨てる。**
 * 捨てるのは `%LOCALAPPDATA%\NutPlayer\audio` の中だけで、NAS には触らない。
 */
object StreamingProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        runBlocking { probe(args) }
    }

    private suspend fun probe(args: Array<String>) {
        val settings = DesktopSettingsStore()
        val sessionStore = DesktopSessionStore()

        if (settings.readServerBaseUrl().isBlank() || !sessionStore.hasSession()) {
            error("先に probeServer でログインしておくこと")
        }
        println("接続先: ${settings.readServerBaseUrl()}")

        val network = DesktopNetwork(
            serverUrls = settings,
            sessionStore = sessionStore,
            onSessionLost = object : SessionLostNotifier {
                override fun notifySessionLost() = println("  !! セッションが失われた")
            },
        )

        val library: LibraryRepository = ServerLibraryRepository(
            api = network.api,
            mapper = TrackDomainMapper(),
            errorMapper = network.errorMapper,
        )

        /*
         * 上限は `-Plimit=<MB>` で上書きできる。**捨てる動きを確かめるため**で、
         * 既定（8GB）のままではこの検証で埋まらない。
         */
        val limitBytes = args.getOrNull(1)?.toLongOrNull()?.times(1024 * 1024)
            ?: DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES
        val cache = AudioCache(DesktopStorage.directory.resolve("audio")) { limitBytes }

        /*
         * **画面と同じ鍵を使う**（docs/adr/0069 決定3）。ここで別の鍵を作ると、
         * アプリが落としたものをこの検証が読めず、逆も同じになる。
         */
        val cacheKey = CacheKeyStore().loadOrCreate()
        if (cacheKey.isFresh) println("  鍵を作った（手元のキャッシュは読めないので捨てられる）")

        val sources = HttpAudioSourceFactory(
            client = network.streamingClient,
            serverUrls = settings,
            cache = cache,
            cipher = CacheCipher(cacheKey.secret),
        )
        println("キャッシュ上限: ${limitBytes / 1024 / 1024} MB")

        println("--- 同期 ---")
        val startedSync = System.nanoTime()
        when (val result = library.sync()) {
            is AppResult.Failure -> {
                println("  失敗: ${result.error}")
                return
            }

            is AppResult.Success -> println(
                "  ${result.value.updatedCount} 件 / ${elapsedMs(startedSync)}ms",
            )
        }

        val albums = library.observeAlbums(AlbumFilter.All).first()
        println("  アルバム ${albums.size} 件 / アーティスト ${library.observeArtists().first().size} 名")

        val album = args.getOrNull(0)?.takeIf { it.isNotBlank() }?.let { id -> albums.first { it.id == AlbumId(id) } }
            ?: albums.first { it.isHighResolution }
        val tracks = library.observeTracks(album.id).first()
        println("  対象: ${album.title} / ${album.albumArtist.value} / ${tracks.size} 曲")

        val firstTrackBytes = checkRangeSupport(network, settings, tracks.first())
        forgetCacheOf(cache, tracks)

        /*
         * 出力方式は `-Pmode=exclusive|shared-bp` で切り替える（docs/adr/0050・0052）。
         *
         * **自前の WASAPI を通る経路は共有より周期の詰まり方が違う。**
         * ストリーミングと先読みを回した状態で途切れないかは、ここでしか
         * 見られない（ローカル再生では負荷が違う）。
         */
        val mode = when (args.getOrNull(2)?.lowercase()) {
            "exclusive" -> AudioOutputMode.ExclusiveBitPerfect
            "shared-bp" -> AudioOutputMode.SharedBitPerfect
            else -> AudioOutputMode.Shared
        }
        val player = DesktopPlayer(
            sources = sources,
            initialOutput = OutputSettings(deviceId = "", mode = mode),
        )
        println(
            "出力方式: ${OutputTransport.of(mode).label}" +
                if (mode.isBitPerfect) "（ビットパーフェクト）" else "",
        )
        val playAlbum = PlayAlbumUseCase(library, QueueStarter(player, Random.Default))

        player.use {
            println("--- 再生（落としながら鳴らす） ---")
            val startedPlay = System.nanoTime()
            playAlbum(album.id)

            if (awaitPlaying(player, timeoutMs = FIRST_SOUND_TIMEOUT_MS) == null) {
                println("  !! ${FIRST_SOUND_TIMEOUT_MS}ms 待っても鳴り出さなかった: ${player.state.value}")
                return@use
            }
            val track = player.state.value.currentTrack
            println(
                "  鳴り出すまで ${elapsedMs(startedPlay)}ms" +
                    " / ${track?.title} / ${track?.quality?.sampleRateHz}Hz" +
                    " ${track?.quality?.bitDepth ?: "-"}bit",
            )

            report(player, "5秒後", waitMs = 5_000)

            // **まだ落としていない先へ飛ぶ。** ここが Range 方式の勘所。
            println("--- 未取得の位置へシーク ---")
            val seekTarget = ((track?.durationSeconds ?: 0.0) * 0.8 * 1000).toLong()
            val startedSeek = System.nanoTime()
            player.seekTo(seekTarget)
            if (awaitPosition(player, atLeastMs = seekTarget, timeoutMs = SEEK_TIMEOUT_MS) != null) {
                println("  ${seekTarget / 1000}秒 へ飛んで鳴り出すまで ${elapsedMs(startedSeek)}ms")
            } else {
                println("  !! ${SEEK_TIMEOUT_MS}ms 待っても飛べなかった: ${player.state.value}")
            }
            report(player, "シーク後", waitMs = 2_000)

            println("--- 次の曲（先読みが効いていれば待たない） ---")
            val playingNow = player.state.value.currentTrack?.title
            val startedNext = System.nanoTime()
            player.skipToNext()
            if (awaitPlaying(player, FIRST_SOUND_TIMEOUT_MS, notTrack = playingNow) != null) {
                println("  鳴り出すまで ${elapsedMs(startedNext)}ms / ${player.state.value.currentTrack?.title}")
            }
            report(player, "3秒後", waitMs = 3_000)

            reportAutoAdvance(player)

            println("--- 途切れ ---")
            println("  アンダーラン ${player.underrunCount} 回（リングの枯渇）")
            println("  締切落ち ${player.lateEventCount} 回（機器側。周期 ${player.outputPeriodFrames} フレーム）")

            println("--- 2回目（1曲目を落とし切っていれば速い） ---")
            player.stopAndClear()
            // 止まり切るのを待つ。読み込み中の曲を取り消してから始めないと、
            // 前の読み込みの尻尾を測ってしまう。
            Thread.sleep(1_500)
            val startedAgain = System.nanoTime()
            playAlbum(album.id)
            if (awaitPlaying(player, FIRST_SOUND_TIMEOUT_MS) != null) {
                println("  鳴り出すまで ${elapsedMs(startedAgain)}ms")
            }

            // **落とし切ったら本ファイルへ昇格するか。** ここを外すと毎回落とし直しになる。
            println("--- 落とし切ったら本ファイルへ ---")
            val promoted = reportPromotion(cache, tracks.first(), firstTrackBytes) {
                runBlocking { player.stopAndClear() }
            }

            if (promoted) {
                println("--- 揃ったキャッシュから ---")
                Thread.sleep(1_000)
                val startedCached = System.nanoTime()
                playAlbum(album.id)
                if (awaitPlaying(player, FIRST_SOUND_TIMEOUT_MS) != null) {
                    println("  鳴り出すまで ${elapsedMs(startedCached)}ms（取りに行かない）")
                }
                player.stopAndClear()
                Thread.sleep(500)
            }
        }

        println("--- キャッシュ ---")
        val counts = cache.countByState()
        val sizeBytes = cache.sizeBytes()
        println("  ${cache.directory}")
        println("  ${sizeBytes / MIB} MB / 上限 ${limitBytes / MIB} MB")
        println("  揃った ${counts.complete} 件 / 落としかけ ${counts.partial} 件")
        println(
            if (sizeBytes <= limitBytes + OVERSHOOT_ALLOWANCE_BYTES) {
                "  上限に収まっている"
            } else {
                "  !! 上限を大きく超えている"
            },
        )
    }

    /**
     * **曲が最後まで流れて次へ移るところ**を見る（docs/adr/0044）。
     *
     * 1曲まるごと待つわけにいかないので、終わり際へシークして end を作る。
     *
     * 見たいのは2つ。
     *
     * 1. **アンダーランが増えないこと。** 増えていれば曲間で音が途切れている
     * 2. **曲名が早く変わらないこと。** 前の曲の最後の表示位置が長さに届いていれば、
     *    表示は音に追随している（docs/adr/0045）
     */
    private fun reportAutoAdvance(player: DesktopPlayer) {
        println("--- 自動で次の曲へ（曲間） ---")

        val track = player.state.value.currentTrack
        val duration = track?.durationSeconds ?: 0.0
        if (duration <= TAIL_SECONDS) {
            println("  曲が短すぎて確かめられない")
            return
        }

        /*
         * **終わり際へ飛ばす操作と、曲が変わる瞬間を分けて数える。**
         *
         * まとめて数えると、シークで捨てた分の途切れを曲間の途切れと読み違える。
         * 実際に一度読み違えた。
         */
        val beforeSeek = player.underrunCount
        println("  残り ${TAIL_SECONDS.toInt()} 秒へ飛ばす: ${track?.title}")
        player.seekTo(((duration - TAIL_SECONDS) * 1000).toLong())

        Thread.sleep(1_500)
        val afterSeek = player.underrunCount
        println("  シークで ${afterSeek - beforeSeek} 回")

        val lastPosition = awaitTrackChange(player, track?.title, AUTO_ADVANCE_TIMEOUT_MS)
        if (lastPosition == null) {
            println("  !! 次の曲へ移らなかった: ${player.state.value}")
            return
        }
        println("  次の曲へ移った: ${player.state.value.currentTrack?.title}")

        val durationMs = (duration * 1000).toLong()
        val early = durationMs - lastPosition
        println(
            "  前の曲の最後の表示 ${lastPosition}ms / 長さ ${durationMs}ms（${early}ms 手前）" +
                if (early <= PUBLISH_INTERVAL_MS) "" else "  !! 曲名が音より早く変わっている",
        )

        Thread.sleep(3_000)
        val afterChange = player.underrunCount
        println(
            "  曲間で ${afterChange - afterSeek} 回 " +
                if (afterChange == afterSeek) "（途切れていない）" else "!! 曲間で途切れた",
        )
    }

    /**
     * 曲名が変わるまで待ち、**変わる直前に表示されていた位置**を返す。
     *
     * 表示が音より早く変わっていれば、この値が曲の長さに届かない。
     */
    private tailrec fun awaitTrackChange(
        player: DesktopPlayer,
        previousTitle: String?,
        timeoutMs: Long,
        waited: Long = 0L,
        lastPosition: Long = 0L,
    ): Long? {
        val state = player.state.value
        if (state is PlaybackState.Playing && state.track.title != previousTitle) return lastPosition
        if (waited >= timeoutMs) return null

        val position = when (state) {
            is PlaybackState.Playing -> state.positionMs
            is PlaybackState.Paused -> state.positionMs
            else -> lastPosition
        }
        Thread.sleep(POLL_MS)
        return awaitTrackChange(player, previousTitle, timeoutMs, waited + POLL_MS, maxOf(lastPosition, position))
    }

    /**
     * サーバが Range に応えるか。**応えないならこの方式は成立しない。**
     *
     * 206 が返らなければ丸ごと送ってくるので、落とし切ってから鳴らす形に戻る。
     */
    private suspend fun checkRangeSupport(
        network: DesktopNetwork,
        settings: DesktopSettingsStore,
        track: Track,
    ): Long {
        val url = StreamUrls.stream(settings.readServerBaseUrl(), track.id, StreamQuality.ORIGIN)
        val request = Request.Builder().url(url).header("Range", "bytes=0-1023").build()

        return runCatching {
            network.streamingClient.newCall(request).execute().use { response ->
                println("--- Range ---")
                val contentRange = response.header("Content-Range")
                println("  ${response.code} ${response.message} / Content-Range: $contentRange")
                if (response.code != 206) {
                    println("  !! 206 が返らない。サーバは Range に応えていない")
                }
                contentRange?.substringAfterLast('/')?.toLongOrNull() ?: 0L
            }
        }.getOrElse {
            println("  !! Range の確認に失敗: $it")
            0L
        }
    }

    /**
     * 落とし切ってから止め、**本ファイルへ昇格したか**を見る。
     *
     * 昇格しないと、次に同じ曲を聴くときにまた 80MB 取りに行くことになる。
     */
    private fun reportPromotion(
        cache: AudioCache,
        track: Track,
        totalBytes: Long,
        stop: () -> Unit,
    ): Boolean {
        val complete = cache.completeFileOf(track.id)
        val partial = cache.partialFileOf(track.id)

        if (totalBytes <= 0L) {
            println("  大きさが分からないので確かめられない")
            stop()
            return false
        }

        println("  ${totalBytes / 1024 / 1024} MB を落とし切るのを待つ")
        val waited = awaitFileSize(partial, totalBytes, DOWNLOAD_TIMEOUT_MS)
        if (waited == null) {
            println("  !! ${DOWNLOAD_TIMEOUT_MS}ms 待っても落とし切らなかった")
            stop()
            return false
        }
        println("  末尾まで届くまで ${waited}ms")

        /*
         * **末尾に届いても揃ったとは限らない。**
         *
         * FLAC の先頭には最大 2MB の埋め込みジャケットが入っており、デコーダはそこを
         * 読み飛ばす。読み飛ばした先を要求されると落とし手も飛ぶので、そこが穴になる。
         * 穴は末尾まで落とし終えてから埋めに戻る（docs/adr/0043 決定3）ので、
         * その時間を見てから止める。
         */
        Thread.sleep(GAP_FILL_WAIT_MS)

        stop()
        Thread.sleep(1_000)

        val promoted = Files.exists(complete) && !Files.exists(partial)
        println(if (promoted) "  本ファイルへ昇格した" else "  !! 昇格していない")
        return promoted
    }

    private tailrec fun awaitFileSize(path: Path, atLeast: Long, timeoutMs: Long, waited: Long = 0L): Long? {
        val size = runCatching { path.fileSize() }.getOrDefault(0L)
        if (size >= atLeast) return waited
        if (waited >= timeoutMs) return null
        Thread.sleep(POLL_MS)
        return awaitFileSize(path, atLeast, timeoutMs, waited + POLL_MS)
    }

    /** 対象の曲のキャッシュを捨てる。**冷えた状態を測るため。** */
    private fun forgetCacheOf(cache: AudioCache, tracks: List<Track>) {
        val removed = tracks.sumOf { track ->
            listOf(cache.completeFileOf(track.id), cache.partialFileOf(track.id))
                .count { runCatching { it.deleteIfExists() }.getOrDefault(false) }
        }
        println("  キャッシュを捨てた: $removed 件")
    }

    /**
     * 鳴り出すまで待つ。返すのは待った時間（ms）。時間切れなら null。
     *
     * [notTrack] を渡すと**その曲以外**が鳴り出すのを待つ。曲送りの計測で、
     * 前の曲が鳴ったままなのを「もう鳴った」と読み違えないため（実際にやった）。
     */
    private tailrec fun awaitPlaying(
        controller: PlaybackController,
        timeoutMs: Long,
        waited: Long = 0,
        notTrack: String? = null,
    ): Long? {
        val state = controller.state.value
        if (state is PlaybackState.Playing && state.track.title != notTrack) return waited
        if (state is PlaybackState.Failed) {
            println("  !! ${state.error}")
            return null
        }
        if (waited >= timeoutMs) return null
        Thread.sleep(POLL_MS)
        return awaitPlaying(controller, timeoutMs, waited + POLL_MS, notTrack)
    }

    /** シーク先が実際に鳴り出すまで待つ。位置が動いたかで見る。 */
    private tailrec fun awaitPosition(
        controller: PlaybackController,
        atLeastMs: Long,
        timeoutMs: Long,
        waited: Long = 0,
    ): Long? {
        val state = controller.state.value
        if (state is PlaybackState.Playing && state.positionMs >= atLeastMs) return waited
        if (state is PlaybackState.Failed) {
            println("  !! ${state.error}")
            return null
        }
        if (waited >= timeoutMs) return null
        Thread.sleep(POLL_MS)
        return awaitPosition(controller, atLeastMs, timeoutMs, waited + POLL_MS)
    }

    private fun report(controller: PlaybackController, label: String, waitMs: Long) {
        Thread.sleep(waitMs)
        val state = controller.state.value
        val position = when (state) {
            is PlaybackState.Playing -> state.positionMs
            is PlaybackState.Paused -> state.positionMs
            else -> 0L
        }
        println("  [$label] ${state::class.simpleName} / ${position / 1000}秒 / ${state.currentTrack?.title}")
    }

    private fun elapsedMs(startedAt: Long): Long = (System.nanoTime() - startedAt) / 1_000_000

    /** 鳴り出すのを待つ上限。Range で食わせるなら数秒で足りるはず。 */
    private const val FIRST_SOUND_TIMEOUT_MS = 60_000L

    private const val SEEK_TIMEOUT_MS = 20_000L

    /** 曲の終わりを作るために、残りここまで飛ばす。 */
    private const val TAIL_SECONDS = 4.0

    private const val AUTO_ADVANCE_TIMEOUT_MS = 30_000L

    /** 1曲（80MB 前後）の末尾まで届くのを待つ上限。3.2MB/s なら 30 秒弱。 */
    private const val DOWNLOAD_TIMEOUT_MS = 120_000L

    /** 穴を埋めに戻る時間。埋めるのは埋め込みジャケットぶん（最大 2MB）。 */
    private const val GAP_FILL_WAIT_MS = 10_000L

    /** 状態を見に行く間隔。**測る値の刻みになる**ので細かくする。 */
    private const val POLL_MS = 20L

    /** `DesktopPlayer` が位置を流す間隔。表示の遅れの下限になる。 */
    private const val PUBLISH_INTERVAL_MS = 200L

    /** 上限を超えてから捨てるので、1曲ぶんは超える。 */
    private const val OVERSHOOT_ALLOWANCE_BYTES = 200L * 1024 * 1024

    private const val MIB = 1024L * 1024
}
