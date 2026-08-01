package com.mixednuts.nutplayer.playback.effect.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10

class BiquadDesignerTest {

    private val coefficients = BiquadCoefficients()

    private fun gainDbAt(frequencyHz: Double, sampleRateHz: Int): Double {
        val omega = 2.0 * PI * frequencyHz / sampleRateHz
        return 10.0 * log10(coefficients.magnitudeSquaredAt(omega))
    }

    @Test
    fun `ゲイン 0 dB のピーキングは恒等になる`() {
        BiquadDesigner.peaking(coefficients, 1_000.0, 44_100, q = 0.7, gainDb = 0.0)

        assertEquals(1.0, coefficients.b0, 1e-12)
        assertEquals(0.0, coefficients.b1, 1e-12)
        assertEquals(0.0, coefficients.b2, 1e-12)
        assertEquals(0.0, coefficients.a1, 1e-12)
        assertEquals(0.0, coefficients.a2, 1e-12)
    }

    @Test
    fun `ピーキングは中心周波数で指定どおりのゲインになる`() {
        BiquadDesigner.peaking(coefficients, 1_000.0, 44_100, q = 0.7, gainDb = 6.0)

        assertEquals(6.0, gainDbAt(1_000.0, 44_100), 0.01)
        // 帯域外は素通し。
        assertEquals(0.0, gainDbAt(20.0, 44_100), 0.2)
    }

    @Test
    fun `ローシェルフは低域を持ち上げ Nyquist 付近では素通し`() {
        BiquadDesigner.lowShelf(coefficients, 100.0, 44_100, slope = 0.9, gainDb = 6.0)

        assertEquals(6.0, gainDbAt(10.0, 44_100), 0.1)
        assertEquals(0.0, gainDbAt(20_000.0, 44_100), 0.1)
    }

    @Test
    fun `ハイシェルフは高域を持ち上げ DC 付近では素通し`() {
        BiquadDesigner.highShelf(coefficients, 6_000.0, 44_100, slope = 0.9, gainDb = 6.0)

        assertEquals(6.0, gainDbAt(20_000.0, 44_100), 0.2)
        assertEquals(0.0, gainDbAt(10.0, 44_100), 0.1)
    }

    @Test
    fun `全レートと全ゲインの組で係数が有限かつ安定になる`() {
        val rates = listOf(44_100, 48_000, 88_200, 96_000, 192_000)
        val bands = listOf(100.0, 400.0, 2_000.0, 6_000.0)

        rates.forEach { rate ->
            bands.forEach { frequency ->
                (-12..12).forEach { gain ->
                    BiquadDesigner.peaking(coefficients, frequency, rate, 0.7, gain.toDouble())
                    assertFiniteAndStable("peaking $frequency Hz / $rate Hz / $gain dB")

                    BiquadDesigner.lowShelf(coefficients, frequency, rate, 0.9, gain.toDouble())
                    assertFiniteAndStable("lowShelf $frequency Hz / $rate Hz / $gain dB")

                    BiquadDesigner.highShelf(coefficients, frequency, rate, 0.9, gain.toDouble())
                    assertFiniteAndStable("highShelf $frequency Hz / $rate Hz / $gain dB")
                }
            }
        }
    }

    @Test
    fun `Nyquist を超える指定はクランプされる`() {
        // 44.1 kHz で 20 kHz のローパスは 0.45*fs = 19,845 Hz で止まる。
        BiquadDesigner.lowPass(coefficients, 20_000.0, 44_100, q = 0.707)

        assertFiniteAndStable("lowPass 20 kHz / 44.1 kHz")
    }

    @Test
    fun `ローパスは高域を落としハイパスは低域を落とす`() {
        BiquadDesigner.lowPass(coefficients, 1_000.0, 44_100, q = 0.707)
        assertTrue("ローパスが高域を落としていない", gainDbAt(10_000.0, 44_100) < -30.0)
        assertEquals(0.0, gainDbAt(50.0, 44_100), 0.1)

        BiquadDesigner.highPass(coefficients, 1_000.0, 44_100, q = 0.707)
        assertTrue("ハイパスが低域を落としていない", gainDbAt(50.0, 44_100) < -30.0)
        assertEquals(0.0, gainDbAt(15_000.0, 44_100), 0.1)
    }

    private fun assertFiniteAndStable(label: String) {
        listOf(
            coefficients.b0,
            coefficients.b1,
            coefficients.b2,
            coefficients.a1,
            coefficients.a2,
        ).forEach {
            assertTrue("$label: 係数が有限でない ($it)", it.isFinite())
        }
        assertTrue("$label: 極が単位円の外にある", coefficients.isStable)
    }
}
