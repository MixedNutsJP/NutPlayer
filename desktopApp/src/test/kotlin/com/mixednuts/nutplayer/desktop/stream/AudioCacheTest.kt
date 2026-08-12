package com.mixednuts.nutplayer.desktop.stream

import com.mixednuts.nutplayer.domain.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileTime
import kotlin.io.path.exists

/**
 * [AudioCache] の検証（docs/adr/0045）。
 *
 * 見るのは3つ。**捨てる順序**・**上限を下回ったら止めること**・
 * **使っているファイルが残ること**。
 */
class AudioCacheTest {

    @Test
    fun `上限に収まっていれば何も捨てない`() {
        val directory = temporaryDirectory()
        write(directory, "a", size = 100)
        write(directory, "b", size = 100)

        val result = audioCache(directory, limitBytes =1_000).trim()

        assertEquals(0, result.deletedCount)
        assertEquals(200L, result.sizeBytes)
        assertTrue(directory.resolve("a").exists())
    }

    @Test
    fun `超えたら古いものから捨てる`() {
        val directory = temporaryDirectory()
        write(directory, "old", size = 100, modifiedMillis = 1_000)
        write(directory, "middle", size = 100, modifiedMillis = 2_000)
        write(directory, "new", size = 100, modifiedMillis = 3_000)

        val result = audioCache(directory, limitBytes =150).trim()

        // 150 を下回るまで。100 になった時点で止まる。
        assertEquals(2, result.deletedCount)
        assertEquals(200L, result.freedBytes)
        assertEquals(100L, result.sizeBytes)

        assertFalse(directory.resolve("old").exists())
        assertFalse(directory.resolve("middle").exists())
        assertTrue(directory.resolve("new").exists())
    }

    @Test
    fun `使った印を押すと捨てられなくなる`() {
        val directory = temporaryDirectory()
        write(directory, "old", size = 100, modifiedMillis = 1_000)
        write(directory, "new", size = 100, modifiedMillis = 3_000)

        val cache = audioCache(directory, limitBytes =150)
        cache.touch(directory.resolve("old"))
        cache.trim()

        // 印を押した方が新しくなるので、押していない方が消える。
        assertTrue(directory.resolve("old").exists())
        assertFalse(directory.resolve("new").exists())
    }

    /**
     * **この設計はここに寄りかかっている**（docs/adr/0045 決定3）。
     *
     * 押さえている曲は、揃ったものも落としかけも捨てない。
     */
    @Test
    fun `押さえている曲は捨てない`() {
        val directory = temporaryDirectory()
        write(directory, "10", size = 100, modifiedMillis = 1_000)
        write(directory, "10${AudioCache.PARTIAL_SUFFIX}", size = 100, modifiedMillis = 1_000)
        write(directory, "20", size = 100, modifiedMillis = 3_000)

        val cache = audioCache(directory, limitBytes =50)
        val claim = cache.claim(TrackId(10))
        cache.trim()

        assertTrue(directory.resolve("10").exists())
        assertTrue(directory.resolve("10${AudioCache.PARTIAL_SUFFIX}").exists())
        assertFalse(directory.resolve("20").exists())

        // 外せば捨てられるようになる。
        cache.release(claim)
        cache.trim()
        assertFalse(directory.resolve("10").exists())
    }

    /**
     * **OS に頼れないことの記録。**
     *
     * 「開いているファイルは消せない」は Windows でも成り立たない。
     * Java の `FileChannel` は `FILE_SHARE_DELETE` を付けて開くので、
     * 落としかけを掴んだままでも消せてしまう。だから [AudioCache.claim] が要る。
     */
    @Test
    fun `開いていても消せてしまう`() {
        val directory = temporaryDirectory()
        write(directory, "inUse", size = 100)

        FileChannel.open(directory.resolve("inUse"), StandardOpenOption.READ).use {
            Files.deleteIfExists(directory.resolve("inUse"))
        }

        assertFalse(directory.resolve("inUse").exists())
    }

    @Test
    fun `落としかけと揃ったものを数え分ける`() {
        val directory = temporaryDirectory()
        write(directory, "a", size = 10)
        write(directory, "b", size = 10)
        write(directory, "c${AudioCache.PARTIAL_SUFFIX}", size = 10)

        val counts = audioCache(directory, limitBytes =1_000).countByState()

        assertEquals(2, counts.complete)
        assertEquals(1, counts.partial)
    }

    /** 上限は毎回読み直される（docs/adr/0046）。ここでは動かさないので固定値を返す。 */
    private fun audioCache(directory: Path, limitBytes: Long): AudioCache =
        AudioCache(directory) { limitBytes }

    private fun temporaryDirectory(): Path =
        Files.createTempDirectory("nutplayer-cache").also { it.toFile().deleteOnExit() }

    private fun write(directory: Path, name: String, size: Int, modifiedMillis: Long? = null) {
        val path = directory.resolve(name)
        Files.write(path, ByteArray(size))
        modifiedMillis?.let { Files.setLastModifiedTime(path, FileTime.fromMillis(it)) }
        path.toFile().deleteOnExit()
    }
}
