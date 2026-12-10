package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.local.LocalLibraryScanner
import com.mixednuts.nutplayer.local.PathAudioFileWalker
import com.mixednuts.nutplayer.local.ScannedTrack
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.system.measureNanoTime

/**
 * 手元のフォルダを歩いて [Track] が作れるかを、実データで確かめる
 * （[ADR-0070](../../../../../../../docs/adr/0070-play-a-local-library-without-the-server.md) の宿題）。
 *
 * ```
 * ./gradlew :desktopApp:probeLocalScan -Pmusic=<dir>
 * ```
 *
 * **音は鳴らない。通信もしない。読み取りだけで、何も書かない。**
 *
 * 見たいのは6つ。
 *
 * 1. **どれだけ時間がかかるか。** 決定9（永続化しない）の裏付け
 * 2. **何曲見つかるか。** 取りこぼしが無いか
 * 3. **タグが読めているか。** フォルダ構成で埋めた割合
 * 4. **文字化けしていないか。** CP932 の拾い直しが効いているか（docs/adr/0070 決定7）
 * 5. **id が安定しているか。** 2回歩いて同じ id になるか（決定3）
 * 6. **id が衝突していないか**
 */
object LocalScanProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        val root = args.getOrNull(0)?.let(Path::of)
        if (root == null || !root.isDirectory()) {
            println("音源の置き場を -Pmusic=<dir> で渡すこと")
            return
        }

        println("対象: $root")
        println()

        val scanner = LocalLibraryScanner()
        // 歩き方はファイルシステム（docs/adr/0076 決定3）。
        val walker = PathAudioFileWalker(root, LocalLibraryScanner.DEFAULT_EXTENSIONS)

        val scannedFirst: List<ScannedTrack>
        val coldNanos = measureNanoTime { scannedFirst = scanner.scan(walker) }

        /*
         * **2回目は索引を渡す**（docs/adr/0070 決定9）。
         * 変わったものが無ければタグは1つも読み直さないはずで、
         * 残るのは「歩く時間」だけになる。
         */
        val scannedSecond: List<ScannedTrack>
        val warmNanos = measureNanoTime { scannedSecond = scanner.scan(walker, scannedFirst) }

        val first = scannedFirst.map { it.track }
        val second = scannedSecond.map { it.track }

        reportTiming(first.size, coldNanos, warmNanos)
        reportCoverage(first)
        reportCodecs(first)
        reportStability(first, second)
        reportSuspiciousText(first)
    }

    private fun reportTiming(count: Int, coldNanos: Long, warmNanos: Long) {
        println("--- 時間（決定9 の裏付け）---")
        val cold = coldNanos / 1_000_000.0
        val warm = warmNanos / 1_000_000.0
        println("  索引なし（全件タグを読む）  ${"%.0f".format(cold)} ms（$count 曲）")
        println("  索引あり（歩くだけ）        ${"%.0f".format(warm)} ms")
        if (count > 0) {
            println("  1曲あたり ${"%.2f".format(cold / count)} ms → ${"%.2f".format(warm / count)} ms")
        }
        if (warm > 0.0) {
            println("  **${"%.1f".format(cold / warm)} 倍速くなった**（docs/adr/0070 決定9）")
        }

        /*
         * **サーバ同期の実測は 1 秒強**（docs/adr/0042）。
         * 決定9 が効くのは2回目以降なので、見るのはそちら。
         */
        println(
            when {
                warm <= 3_000 -> "  → 2回目はサーバ同期（実測 1 秒強）と同じ桁。**決定9 が効いている**"
                warm <= 10_000 -> "  → 2回目でも 1 桁遅い。歩くこと自体が重い"
                else -> "  → **2回目でも遅い。歩くこと自体が支配的で、決定9 では足りない**"
            },
        )
        println()
    }

    private fun reportCoverage(tracks: List<Track>) {
        println("--- タグが読めているか ---")
        if (tracks.isEmpty()) return

        // フォルダ構成で埋めた印。曲名がファイル名そのままなら、タグが無かった可能性が高い。
        val missingAlbumArtist = tracks.count { it.albumArtist.value == LocalLibraryScanner.UNKNOWN_ARTIST }
        val noDuration = tracks.count { it.durationSeconds <= 0.0 }
        val noRate = tracks.count { it.quality.sampleRateHz <= 0 }
        val withArtwork = tracks.count { it.hasArtwork }

        line("ALBUMARTIST が埋まらなかった", missingAlbumArtist, tracks.size)
        line("長さが取れなかった", noDuration, tracks.size)
        line("レートが取れなかった", noRate, tracks.size)
        line("埋め込みジャケットあり", withArtwork, tracks.size)

        println("  アルバム ${tracks.map { it.albumId }.distinct().size} 件" +
            " / アーティスト ${tracks.map { it.albumArtist }.distinct().size} 名")
        println()
    }

    private fun reportCodecs(tracks: List<Track>) {
        println("--- 形式の内訳 ---")
        tracks.groupingBy { it.quality.codec }.eachCount()
            .toList()
            .sortedByDescending { it.second }
            .forEach { (codec, count) ->
                val note = if (codec == AudioCodec.AAC) "  ← **Windows では鳴らない**（決定10）" else ""
                println("  $codec: $count$note")
            }
        val hiRes = tracks.count { it.quality.isHighResolution }
        println("  ハイレゾ: $hiRes")
        println()
    }

    private fun reportStability(first: List<Track>, second: List<Track>) {
        println("--- id の安定と衝突（決定3）---")

        val firstIds = first.associate { it.id to it.relativePath }
        val secondIds = second.associate { it.id to it.relativePath }
        println(
            if (firstIds == secondIds) {
                "  2回歩いて同じ id になった"
            } else {
                "  **2回で id が変わった。決定3 が成立していない**"
            },
        )

        val distinct = first.map { it.id }.distinct().size
        println(
            if (distinct == first.size) {
                "  id の衝突なし（${first.size} 曲）"
            } else {
                "  **id が衝突している: ${first.size - distinct} 件**"
            },
        )
        println()
    }

    /**
     * 文字化けの当たりを付ける（docs/adr/0070 決定7）。
     *
     * **U+FFFD が出ていたら負け。** [TagText][com.mixednuts.nutplayer.tag.TagText] は
     * 置き換えを禁じているので、本来は出ないはず。出たら読み手のどこかが
     * 素の `String(bytes, …)` を使っている。
     */
    private fun reportSuspiciousText(tracks: List<Track>) {
        println("--- 文字化けの当たり（決定7）---")

        val replaced = tracks.filter { track ->
            REPLACEMENT in track.title || REPLACEMENT in track.albumTitle ||
                REPLACEMENT in track.albumArtist.value
        }
        if (replaced.isEmpty()) {
            println("  U+FFFD は出ていない")
        } else {
            println("  **U+FFFD が ${replaced.size} 曲に出ている**")
            replaced.take(5).forEach { println("    ${it.relativePath}") }
        }

        println("  曲名の抜き取り（目で見る）:")
        tracks.asSequence()
            .filter { it.title.any { char -> char.code > 0x7F } }
            .take(8)
            .forEach { println("    ${it.albumArtist.value} / ${it.albumTitle} / ${it.title}") }
        println()
    }

    private fun line(label: String, count: Int, total: Int) {
        val percent = if (total == 0) 0.0 else count * 100.0 / total
        println("  $label: $count / $total（${"%.1f".format(percent)}%）")
    }

    private const val REPLACEMENT = '�'
}
