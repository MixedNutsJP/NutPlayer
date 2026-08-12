package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectSliderScaleTest {

    @Test
    fun `中央付近はフラットにスナップする`() {
        assertEquals(0f, EffectSliderScale.snapGainDb(0.3f), 0f)
        assertEquals(0f, EffectSliderScale.snapGainDb(-0.5f), 0f)
        assertEquals(1.2f, EffectSliderScale.snapGainDb(1.2f), 0f)
    }

    @Test
    fun `フィルタも中央付近でバイパスにスナップする`() {
        assertEquals(0f, EffectSliderScale.snapFilter(0.03f), 0f)
        assertEquals(-0.4f, EffectSliderScale.snapFilter(-0.4f), 0f)
    }

    @Test
    fun `ゲイン表示に符号が付く`() {
        assertEquals("+3.0 dB", EffectSliderScale.formatGain(GainDb.of(3f)))
        assertEquals("-6.0 dB", EffectSliderScale.formatGain(GainDb.of(-6f)))
        assertEquals("0.0 dB", EffectSliderScale.formatGain(GainDb.Flat))
    }

    @Test
    fun `フィルタの表示が掃引の向きと一致する`() {
        assertEquals("バイパス", EffectSliderScale.formatFilter(FilterPosition.Bypass))

        // ローパス全開は 200 Hz、ハイパス全開は 4 kHz（docs/07 §5）。
        assertEquals("LPF 200 Hz", EffectSliderScale.formatFilter(FilterPosition.of(-1f)))
        assertEquals("HPF 4.0 kHz", EffectSliderScale.formatFilter(FilterPosition.of(1f)))

        // 半分の位置は対数掃引なので幾何平均に近い値になる。
        val half = EffectSliderScale.formatFilter(FilterPosition.of(-0.5f))
        assertTrue("中間が対数掃引になっていない: $half", half.startsWith("LPF 2.0 kHz"))
    }

    @Test
    fun `効果量と深さは百分率で出る`() {
        assertEquals("100%", EffectSliderScale.formatIntensity(EffectIntensity.Full))
        assertEquals("50%", EffectSliderScale.formatIntensity(EffectIntensity.of(0.5f)))
        assertEquals("0%", EffectSliderScale.formatDepth(0f))
    }

    @Test
    fun `効果量 0 はバイパスと明示する`() {
        // OFF と同じ音になるので、無反応と誤解されないよう理由を出す。
        assertEquals("0%（バイパス）", EffectSliderScale.formatIntensity(EffectIntensity.of(0f)))
    }
}
