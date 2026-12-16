package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutput
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * 書かれたぶんを数えるだけの出力。**機器を開かない。**
 *
 * **[framesPlayed] は書いた量より [lagFrames] だけ遅れる。**
 * 実機のリングバッファ（`RING_MILLIS` = 500ms ぶん）と同じずれ方にしてある。
 * [ReadTally] がここを見ていないことを試験で示すための仕掛け（docs/adr/0081）。
 *
 * 書き込みは**常に全部受け取る。** 溜まりが減る仕組みを持たない偽物で
 * `Step.OutputFull` を返すと、待っても空かずに回り続けることになる。
 */
internal class FakeAudioOutput(
    override val sampleRateHz: Int = 96_000,
    override val channelCount: Int = 2,
    /** 鳴り終わりが遅れるフレーム数。既定は 96 kHz での 500ms。 */
    private val lagFrames: Long = 48_000L,
) : AudioOutput {

    private val written = AtomicLong(0L)
    private val held = AtomicReference(PlaybackVolume.Full)

    override val deviceName: String = "偽の出力"

    override val writableFrames: Int = Int.MAX_VALUE

    override val pendingFrames: Int get() = minOf(written.get(), lagFrames).toInt()

    override val volume: PlaybackVolume get() = held.get()

    override fun setVolume(volume: PlaybackVolume) = held.set(volume)

    override val framesPlayed: Long get() = (written.get() - lagFrames).coerceAtLeast(0L)

    override val underrunCount: Long = 0L

    /** 書き込まれた総フレーム数。**鳴った数ではない。** */
    val framesWritten: Long get() = written.get()

    override fun write(samples: FloatArray, offsetFrames: Int, frameCount: Int): Int {
        if (frameCount <= 0) return 0
        written.addAndGet(frameCount.toLong())
        return frameCount
    }

    override fun drain() = Unit

    override fun flush() = written.set(0L)

    override fun close() = Unit
}
