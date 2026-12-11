package com.mixednuts.nutplayer.desktop.openfile

import com.mixednuts.nutplayer.desktop.audio.PlayableFormats
import com.mixednuts.nutplayer.local.OneOffTrackFactory
import com.mixednuts.nutplayer.local.PathAudioFileRef
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * 外から開かれた1曲の扱いを確かめる（docs/adr/0079）。
 *
 * ```
 * ./gradlew :desktopApp:probeOpenFile -Pfile=<音源のパス>
 * ```
 *
 * **音は鳴らない。** 見たいのは3つ。
 *
 * 1. **タグが読めるか**（走査を通さずに `Track` を1つ作れるか）
 * 2. **ライブラリに触らないか**（相対パスを持たないこと）
 * 3. **単一起動の受け渡しが往復するか**（決定7）
 *
 * 鳴らすところは `probeAudio` が既に担保している（同じ `MiniAudioFileSource`）。
 */
object OpenFileProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val raw = System.getProperty("nutplayer.file")
        if (raw.isNullOrBlank()) {
            println("使い方: ./gradlew :desktopApp:probeOpenFile -Pfile=<音源のパス>")
            return
        }

        val path = Path.of(raw)
        println("対象: $path")
        if (!path.exists()) {
            println("  **無い。** パスを確かめること")
            return
        }
        println()

        probeTrack(path)
        println()
        probeHandoff(path)

        /*
         * **ロックを握ったまま留まる**（`-Phold=<秒>`）。
         * もう1つ走らせて「2つ目は取れない」ことを確かめるための口。
         * 窓は開かないので**音は鳴らない。**
         */
        System.getProperty("nutplayer.hold")?.toLongOrNull()?.let { seconds ->
            println()
            println("--- ロックを $seconds 秒握って留まる ---")
            Thread.sleep(seconds * 1_000)
            println("  離した")
        }
    }

    /** 走査を通さずに `Track` を1つ作る（決定1・5）。 */
    private fun probeTrack(path: Path) {
        println("--- 1曲だけ組み立てる ---")
        val one = OneOffTrackFactory().create(
            PathAudioFileRef(path),
            path.toAbsolutePath().toString(),
        )
        val track = one.track

        println("  曲名        ${track.title}")
        println("  アーティスト ${track.artist}")
        println("  アルバム    ${track.albumTitle}（${track.albumArtist.value}）")
        println("  尺          ${"%.1f".format(track.durationSeconds)} 秒")
        println("  形式        ${track.quality.codec} / ${track.quality.sampleRateHz} Hz" +
            (track.quality.bitDepth?.let { " / ${it}bit" } ?: ""))
        println("  ジャケット   ${if (track.hasArtwork) "あり" else "なし"}")
        println("  id          ${track.id.value}")
        println()

        // **ライブラリに触らないことの検算**（決定3）。
        println("  相対パス     ${track.relativePath ?: "持たない（正しい）"}")
        if (track.relativePath != null) {
            println("  **持ってしまっている。** 根の下だと思って解決され、鳴らなくなる")
        }

        println("  鳴らせるか   ${if (PlayableFormats.supports(track)) "はい" else "いいえ（非対応フォーマット）"}")

        // 同じパスなら同じ id（決定5）。
        val again = OneOffTrackFactory().create(
            PathAudioFileRef(path),
            path.toAbsolutePath().toString(),
        )
        println("  id は安定か   ${if (again.track.id == track.id) "はい" else "**いいえ。キューの引き当てが壊れる**"}")
    }

    /** 2つ目のプロセスから1つ目へ渡す経路（決定7）。 */
    private fun probeHandoff(path: Path) {
        println("--- 単一起動の受け渡し ---")

        val first = SingleInstance.claim()
        println("  1つ目として取れたか   ${if (first) "はい" else "いいえ（既に起動している）"}")

        val absolute = path.toAbsolutePath().toString()
        SingleInstance.requestOpen(absolute)
        val taken = SingleInstance.consumeRequest()
        println("  渡して取り出せたか   ${if (taken == absolute) "はい" else "**いいえ**（取れたのは $taken）"}")

        // **取ったら消えること。** 残ると見張るたびに同じものを鳴らし直す。
        val twice = SingleInstance.consumeRequest()
        println("  2度目は空か         ${if (twice == null) "はい" else "**いいえ。同じ曲を鳴らし続ける**"}")
    }
}
