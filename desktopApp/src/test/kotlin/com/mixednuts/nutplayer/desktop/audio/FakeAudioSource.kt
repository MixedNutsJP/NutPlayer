package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioSource
import java.util.concurrent.atomic.AtomicLong

/**
 * 決めた数だけフレームを返す音源。**`nutaudio.dll` を要らなくするための偽物。**
 *
 * [totalFrames] は**音源が名乗る長さ**、[readableFrames] は**実際に返せる量**。
 * 2つを食い違わせると、壊れたキャッシュ（docs/adr/0073）と同じ状況が作れる。
 */
internal class FakeAudioSource(
    override val totalFrames: Long,
    private val readableFrames: Long = totalFrames,
    override val sampleRateHz: Int = 96_000,
    override val channelCount: Int = 2,
) : AudioSource {

    private val cursor = AtomicLong(0L)

    /** いま何フレーム目を指しているか。 */
    val position: Long get() = cursor.get()

    override fun read(samples: FloatArray, frameCount: Int): Int {
        val remaining = readableFrames - cursor.get()
        if (remaining <= 0L) return 0

        val read = minOf(remaining, frameCount.toLong()).toInt()
        cursor.addAndGet(read.toLong())
        return read
    }

    override fun seekToFrame(frame: Long): Boolean {
        if (frame < 0L || frame > totalFrames) return false
        cursor.set(frame)
        return true
    }

    override fun close() = Unit
}
