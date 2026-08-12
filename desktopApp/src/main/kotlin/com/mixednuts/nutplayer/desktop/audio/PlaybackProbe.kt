package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.usecase.PlayAlbumUseCase
import com.mixednuts.nutplayer.fake.FakeLibraryRepository
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

/**
 * 再生の一連の操作を、**UI と同じ経路**で確かめる（docs/adr/0040）。
 *
 * ```
 * ./gradlew :desktopApp:probePlayback -Pmusic=<dir> [-Palbum=<albumId>]
 * ```
 *
 * 画面を合成クリックで動かすのは当てにならない（利用者のマウスと取り合う）ので、
 * `PlayAlbumUseCase` → `QueueStarter` → `PlaybackController` という
 * **画面が通るのと同じ道**をここから叩いて、状態の遷移を出す。
 *
 * 確かめるのは4つ。
 *
 * 1. 日本語のパスの音源が開けるか（本ライブラリはこれが大半）
 * 2. 位置が進むか
 * 3. シークが効くか
 * 4. 次の曲へ渡るか（**レートが変わっても**）
 */
object PlaybackProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        // `= runBlocking { … }` にすると戻り値が Unit にならず、
        // JVM のエントリポイント（void main）として認識されない。
        runBlocking { probe(args) }
    }

    private suspend fun probe(args: Array<String>) {
        println("nutaudio: ${NutAudioLibrary.version}")

        val sources = LocalFileAudioSourceFactory.fromSystemProperty()
            ?: error("-D${LocalFileAudioSourceFactory.MUSIC_DIR_PROPERTY} に音源のルートを渡すこと")

        val library = FakeLibraryRepository()
        val player = DesktopPlayer(sources = sources)
        val playAlbum = PlayAlbumUseCase(library, QueueStarter(player, Random.Default))

        val albumId = AlbumId(args.getOrNull(0) ?: DEFAULT_ALBUM)

        player.use {
            println("--- アルバムを再生する: ${albumId.value} ---")
            val result = playAlbum(albumId)
            println("開始: $result")

            report(player, "開始直後", waitMs = 1_500)
            report(player, "1.5秒後", waitMs = 1_500)

            println("--- 60 秒へシークする ---")
            player.seekTo(60_000)
            report(player, "シーク後", waitMs = 800)

            println("--- 一時停止する ---")
            player.pause()
            val paused = report(player, "一時停止", waitMs = 800)
            report(player, "1秒待つ", waitMs = 1_000).also {
                println(if (it == paused) "  位置が止まっている: OK" else "  !! 止まっていない")
            }

            println("--- 再開する ---")
            player.play()
            report(player, "再開", waitMs = 1_200)

            println("--- 次の曲へ（レートが変わる場合もある） ---")
            player.skipToNext()
            report(player, "次の曲", waitMs = 1_500)

            println("--- モードを巡回させる ---")
            println("  ${player.mode.value.label} → ${player.mode.value.next().label}")
            player.setMode(PlaybackMode.REPEAT_ONE)
            // 要求はキュー越しに再生スレッドへ渡るので、反映は即時ではない。
            Thread.sleep(300)
            val applied = player.mode.value
            println("  設定後: ${applied.label}")
            println(if (applied == PlaybackMode.REPEAT_ONE) "  反映: OK" else "  !! 反映されていない")

            println("--- 止めて捨てる ---")
            player.stopAndClear()
            report(player, "停止", waitMs = 500)
        }
    }

    /** いまの状態を1行で出し、位置（ミリ秒）を返す。 */
    private fun report(controller: PlaybackController, label: String, waitMs: Long): Long {
        Thread.sleep(waitMs)
        val state = controller.state.value
        val queue = controller.queue.value
        val position = when (state) {
            is PlaybackState.Playing -> state.positionMs
            is PlaybackState.Paused -> state.positionMs
            is PlaybackState.Buffering -> state.positionMs
            else -> 0L
        }
        val name = state::class.simpleName
        val track = state.currentTrack
        println(
            "  [$label] $name / ${track?.title ?: "-"} / " +
                "${position / 1000}.${(position % 1000) / 100}s / " +
                "${track?.quality?.sampleRateHz ?: 0}Hz / キュー ${queue.currentIndex + 1}/${queue.tracks.size}",
        )
        if (state is PlaybackState.Failed) {
            println("  !! ${state.error}")
        }
        return position
    }

    /** ハイレゾ2曲のアルバム。**曲間でレートが変わらない**ので、まずここで基本を見る。 */
    private const val DEFAULT_ALBUM = "lovelive-aqours-chronicle"
}
