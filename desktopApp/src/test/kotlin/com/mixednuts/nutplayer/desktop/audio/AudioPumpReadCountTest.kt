package com.mixednuts.nutplayer.desktop.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AudioPump] が**音源から読めたフレーム数を数えている**こと（docs/adr/0081 決定1）。
 *
 * ここが狂うと [ReadTally] の判定が丸ごと狂う。
 */
class AudioPumpReadCountTest {

    @Test
    fun `読む前は0`() {
        val pump = AudioPump(FakeAudioSource(totalFrames = 57_600L), FakeAudioOutput())

        assertEquals(0L, pump.framesRead)
    }

    @Test
    fun `1周ぶん読めば1周ぶん数える`() {
        val pump = AudioPump(FakeAudioSource(totalFrames = 57_600L), FakeAudioOutput())

        pump.step()

        assertEquals(AudioPump.CHUNK_FRAMES.toLong(), pump.framesRead)
    }

    @Test
    fun `最後まで流せば総フレーム数と一致する`() {
        val pump = AudioPump(FakeAudioSource(totalFrames = 57_600L), FakeAudioOutput())

        pump.runToEnd()

        assertEquals(57_600L, pump.framesRead)
    }

    /**
     * **今回の不具合の回帰試験**（docs/adr/0081）。
     *
     * 0.6 秒 / 96 kHz を最後まで流す。デバイスは 9,600 フレームしか鳴らし終えていないが、
     * **音源は 57,600 フレームすべて読めている。**
     * 以前はデバイスの側（9,600）で測っていたので異常と判定していた。
     */
    @Test
    fun `1秒未満の音源を流し切っても異常にならない`() {
        val source = FakeAudioSource(totalFrames = 57_600L)
        val output = FakeAudioOutput(lagFrames = 48_000L)
        val pump = AudioPump(source, output)

        pump.runToEnd()

        // デバイスはまだリングぶん鳴らし残している。**ここで測ると 16% に見える。**
        assertEquals(9_600L, output.framesPlayed)

        val tally = ReadTally(pump.framesRead, source.totalFrames, readOrigin = 0L)
        assertEquals(57_600L, tally.framesRead)
        assertFalse(tally.isTooShort())
    }

    /** 名乗った長さより短くしか読めない音源＝壊れたキャッシュ（docs/adr/0073）。 */
    @Test
    fun `途中で読めなくなったら異常になる`() {
        val source = FakeAudioSource(totalFrames = 26_169_120L, readableFrames = 456_192L)
        val pump = AudioPump(source, FakeAudioOutput())

        pump.runToEnd()

        val tally = ReadTally(pump.framesRead, source.totalFrames, readOrigin = 0L)
        assertEquals(456_192L, tally.framesRead)
        assertTrue(tally.isTooShort())
    }

    @Test
    fun `reset で0へ戻る`() {
        val pump = AudioPump(FakeAudioSource(totalFrames = 57_600L), FakeAudioOutput())
        pump.runToEnd()

        pump.reset()

        assertEquals(0L, pump.framesRead)
    }

    /**
     * シークした後は**行き先からの残りと比べる。**
     *
     * `reset` が数を 0 へ戻すので、比べる相手も
     * `totalFrames - readOrigin` にしないと食い違う。
     */
    @Test
    fun `シークしてから読み切れば異常にならない`() {
        val source = FakeAudioSource(totalFrames = 57_600L)
        val pump = AudioPump(source, FakeAudioOutput())

        source.seekToFrame(48_000L)
        pump.reset()
        pump.runToEnd()

        val tally = ReadTally(pump.framesRead, source.totalFrames, readOrigin = 48_000L)
        assertEquals(9_600L, tally.framesRead)
        assertFalse(tally.isTooShort())
    }

    /** シークした行き先を控え忘れると、**正常な再生が異常に見える。** */
    @Test
    fun `シークの行き先を控え忘れると誤判定する`() {
        val source = FakeAudioSource(totalFrames = 57_600L)
        val pump = AudioPump(source, FakeAudioOutput())

        source.seekToFrame(48_000L)
        pump.reset()
        pump.runToEnd()

        val forgotten = ReadTally(pump.framesRead, source.totalFrames, readOrigin = 0L)
        assertTrue(forgotten.isTooShort())
    }
}
