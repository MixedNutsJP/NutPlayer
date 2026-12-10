package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.AudioCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

/**
 * フォルダを歩いて `Track` を作る（docs/adr/0070）。
 *
 * **音源は作らない。** タグの読み取りは各読み手の責任で、
 * ここが見るのは**歩き方・埋め方・索引の効き方**。
 * 拡張子だけで分かることを確かめるので、中身は空でよい。
 */
class LocalLibraryScannerTest {

    private val scanner = LocalLibraryScanner()

    /**
     * 根を渡すだけで歩けるようにする（docs/adr/0076 決定3）。
     *
     * 本体は [AudioFileWalker] を受けるようになったが、**この試験が見たいのは
     * 歩いた後の埋め方と索引の効き方**なので、入口を1つ畳んでおく。
     * SAF 側の歩き方は `androidApp` の試験で見る。
     */
    private fun LocalLibraryScanner.scan(
        root: Path,
        previous: List<ScannedTrack> = emptyList(),
    ): List<ScannedTrack> =
        scan(PathAudioFileWalker(root, LocalLibraryScanner.DEFAULT_EXTENSIONS), previous)

    @Test
    fun `音源だけを拾い、それ以外は飛ばす`() = withTree { root ->
        file(root, "シリーズ/アルバム/01.flac")
        file(root, "シリーズ/アルバム/02.mp3")
        file(root, "シリーズ/アルバム/cover.jpg")
        file(root, "シリーズ/アルバム/歌詞.txt")

        val found = scanner.scan(root)
        assertEquals(2, found.size)
    }

    /**
     * **鳴らせない形式も拾う**（docs/adr/0070 決定10）。
     * 黙って外すと「取り込めていない」と「対応していない」が区別できない。
     */
    @Test
    fun `鳴らせない形式も一覧に出す`() = withTree { root ->
        file(root, "シリーズ/アルバム/01.m4a")

        val found = scanner.scan(root)
        assertEquals(1, found.size)
        assertEquals(AudioCodec.AAC, found.first().track.quality.codec)
    }

    /** タグが読めないとき、**フォルダ構成とファイル名で埋める**。 */
    @Test
    fun `タグが無ければフォルダ構成で埋める`() = withTree { root ->
        file(root, "ラブライブ/Snow halation/01 Snow halation.m4a")

        val track = scanner.scan(root).first().track

        assertEquals("01 Snow halation", track.title)
        assertEquals("ラブライブ", track.series)
        assertEquals("Snow halation", track.albumTitle)
        // **ALBUMARTIST を空にしない。** 空だと無題のアーティストに全部入る。
        assertEquals("ラブライブ", track.albumArtist.value)
    }

    @Test
    fun `相対パスは区切りを揃えて持つ`() = withTree { root ->
        file(root, "a/b/c.flac")

        assertEquals("a/b/c.flac", scanner.scan(root).first().track.relativePath)
    }

    /**
     * **フォルダ名に点が入っていても拡張子を取り違えない**（docs/adr/0076 決定3）。
     *
     * 題材のアルバムが `μ's Complete BEST BOX Chapter.07`。
     * 相対パスの最後の点から後ろを取ると `07/001-Love marginal_15243994.flac`
     * を掴み、**音源を1つも拾えなくなる。**
     */
    @Test
    fun `点を含むフォルダ名でも拡張子を取り違えない`() = withTree { root ->
        file(root, "ラブライブ/μ's/μ's Complete BEST BOX Chapter.07/001-Love marginal.flac")

        val found = scanner.scan(root)
        assertEquals(1, found.size)
        assertEquals(AudioCodec.FLAC, found.first().track.quality.codec)
        assertEquals("001-Love marginal", found.first().track.title)
        assertEquals("μ's Complete BEST BOX Chapter.07", found.first().track.albumTitle)
    }

    /** **非 ASCII の相対パスでも id が安定する**（docs/adr/0076 決定4）。 */
    @Test
    fun `非 ASCII の相対パスでも同じ id が出る`() = withTree { root ->
        val relative = "ラブライブ/μ's/μ's Complete BEST BOX Chapter.07/001-Love marginal.flac"
        file(root, relative)

        val track = scanner.scan(root).first().track
        assertEquals(LocalIds.trackId(relative), track.id)
    }

    @Test
    fun `入れ子の深さに関わらず歩く`() = withTree { root ->
        file(root, "1.flac")
        file(root, "a/2.flac")
        file(root, "a/b/3.flac")
        file(root, "a/b/c/4.flac")

        assertEquals(4, scanner.scan(root).size)
    }

    @Test
    fun `フォルダが無ければ空`() = withTree { root ->
        assertEquals(0, scanner.scan(root.resolve("無い")).size)
    }

    // ---- 索引（docs/adr/0070 決定9） ----

    @Test
    fun `変わっていなければ前回の値をそのまま使う`() = withTree { root ->
        file(root, "a/1.flac")

        val first = scanner.scan(root)
        val second = scanner.scan(root, first)

        assertEquals(1, second.size)
        // **同じインスタンスが返る**＝タグを読み直していない。
        assertTrue("読み直している", first.first() === second.first())
    }

    @Test
    fun `大きさが変われば読み直す`() = withTree { root ->
        val path = file(root, "a/1.flac")
        val first = scanner.scan(root)

        Files.write(path, ByteArray(64))

        val second = scanner.scan(root, first)
        assertNotEquals(first.first().sizeBytes, second.first().sizeBytes)
    }

    @Test
    fun `更新時刻が変われば読み直す`() = withTree { root ->
        val path = file(root, "a/1.flac")
        val first = scanner.scan(root)

        Files.setLastModifiedTime(path, FileTime.fromMillis(first.first().lastModifiedMillis + 10_000))

        val second = scanner.scan(root, first)
        assertNotEquals(first.first().lastModifiedMillis, second.first().lastModifiedMillis)
    }

    @Test
    fun `足されたファイルは索引にあっても拾う`() = withTree { root ->
        file(root, "a/1.flac")
        val first = scanner.scan(root)

        file(root, "a/2.flac")
        assertEquals(2, scanner.scan(root, first).size)
    }

    /** **毎回歩くので、消えたものはその場で落ちる**（決定9 の目的）。 */
    @Test
    fun `消えたファイルは索引にあっても落ちる`() = withTree { root ->
        val path = file(root, "a/1.flac")
        file(root, "a/2.flac")
        val first = scanner.scan(root)
        assertEquals(2, first.size)

        Files.delete(path)
        assertEquals(1, scanner.scan(root, first).size)
    }

    /**
     * ルートが変われば相対パスも変わるので、索引は引き当たらない。
     * **別の曲のタグが付かないこと**を確かめる。
     */
    @Test
    fun `ルートが変われば索引は引き当たらない`() = withTree { root ->
        file(root, "外側/a/1.flac")
        val first = scanner.scan(root)

        val second = scanner.scan(root.resolve("外側"), first)

        assertEquals("a/1.flac", second.first().relativePath)
        assertNotEquals(first.first().relativePath, second.first().relativePath)
    }

    // ---- 道具 ----

    private fun withTree(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("nutplayer-scan-test")
        try {
            block(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    /** 中身は空でよい。**拡張子と位置だけ**を見る試験なので。 */
    private fun file(root: Path, relativePath: String): Path {
        val path = root.resolve(relativePath)
        Files.createDirectories(path.parent)
        Files.write(path, ByteArray(16))
        return path
    }
}
