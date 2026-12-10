package com.mixednuts.nutplayer.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 効果量の畳み込み（docs/adr/0014）。
 *
 * DSP を通さずに検証できるのが、効果量を「信号段」ではなく
 * 「パラメータへの係数」として設計した実利。
 */
class EffectSettingsTest {

    private val loud = EffectSettings(
        vefx = EffectMode.Active(VefxRack(chorus = EffectAmount.Max)),
        equalizer = EqualizerSettings(
            low = GainDb.of(12f),
            lowMid = GainDb.of(-8f),
            hiMid = GainDb.of(4f),
            hi = GainDb.of(-12f),
        ),
        filter = FilterPosition.of(-0.8f),
        intensity = EffectIntensity.Full,
    )

    @Test
    fun `効果量が最大なら同じ参照を返す`() {
        // 既定値なので、ここで copy すると設定変更のたびに無駄なゴミが出る。
        assertSame(loud, loud.resolved())
    }

    @Test
    fun `効果量 50 パーセントで各パラメータが半分になる`() {
        val resolved = loud.copy(intensity = EffectIntensity.of(0.5f)).resolved()

        assertEquals(6f, resolved.equalizer.low.decibels, 1e-4f)
        assertEquals(-4f, resolved.equalizer.lowMid.decibels, 1e-4f)
        assertEquals(2f, resolved.equalizer.hiMid.decibels, 1e-4f)
        assertEquals(-6f, resolved.equalizer.hi.decibels, 1e-4f)
        assertEquals(-0.4f, resolved.filter.value, 1e-4f)
        assertEquals(0.5f, resolved.vefx.effectiveRack.chorus.value, 1e-4f)
    }

    @Test
    fun `効果量 0 は完全バイパスになる`() {
        val resolved = loud.copy(intensity = EffectIntensity.of(0f)).resolved()

        assertEquals(EffectSettings.Default, resolved)
        assertTrue(resolved.isTransparent)
    }

    @Test
    fun `畳み込みは冪等`() {
        // 二重適用が事故として起こり得ない形にしてある。
        // 畳んだ結果の intensity が Full に落ちるのがその担保。
        val once = loud.copy(intensity = EffectIntensity.of(0.3f)).resolved()

        assertNotSame(loud, once)
        assertEquals(once, once.resolved())
        assertSame(once, once.resolved())
    }

    @Test
    fun `Bypass は効果量で変わらない`() {
        val resolved = loud.copy(vefx = EffectMode.Bypass(), intensity = EffectIntensity.of(0.5f))
            .resolved()

        assertTrue(resolved.vefx.isBypassed)
    }

    /**
     * `EQ ONLY`（8つとも深さ 0）は、効果量を掛けても 0 のまま
     * （docs/adr/0071 決定5）。**別の状態へ化けない。**
     */
    @Test
    fun `EQ ONLY は効果量で変わらない`() {
        val eqOnly = EffectMode.Active(VefxRack.Silent)
        val resolved = loud.copy(vefx = eqOnly, intensity = EffectIntensity.of(0.5f)).resolved()

        assertTrue(resolved.vefx.effectiveRack.isSilent)
    }

    /** **8つすべてに効果量が掛かる**（docs/adr/0071 決定6）。 */
    @Test
    fun `効果量は 8 つすべての深さに掛かる`() {
        val all = EffectMode.Active(
            VefxRack(
                echo = EffectAmount.Max,
                reverb = EffectAmount.Max,
                compressor = EffectAmount.Max,
                reverbEx = EffectAmount.Max,
                chorus = EffectAmount.Max,
                flanger = EffectAmount.Max,
                gargle = EffectAmount.Max,
                distortion = EffectAmount.Max,
            ),
        )
        val rack = loud.copy(vefx = all, intensity = EffectIntensity.of(0.25f))
            .resolved().vefx.effectiveRack

        listOf(
            rack.echo, rack.reverb, rack.compressor, rack.reverbEx,
            rack.chorus, rack.flanger, rack.gargle, rack.distortion,
        ).forEach { assertEquals(0.25f, it.value, 1e-4f) }
    }
}
