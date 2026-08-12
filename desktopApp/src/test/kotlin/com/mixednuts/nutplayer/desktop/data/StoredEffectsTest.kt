package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 効果設定の保存形（docs/adr/0051）。
 *
 * **書いて読んで元に戻ること**と、**壊れた値で落ちないこと**を見る。
 * ここが崩れると、設定が黙って初期値へ戻るか、起動できなくなる。
 */
class StoredEffectsTest {

    @Test
    fun `書いて読むと元に戻る`() {
        val original = EffectSettings(
            vefx = Vefx.Flanger(EffectAmount.of(0.7f)),
            equalizer = EqualizerSettings(
                low = GainDb.of(3f),
                lowMid = GainDb.of(-6f),
                hiMid = GainDb.of(0f),
                hi = GainDb.of(12f),
            ),
            filter = FilterPosition.of(-0.4f),
            intensity = EffectIntensity.of(0.8f),
        )

        assertEquals(original, StoredEffects.of(original).toDomain())
    }

    /** すべての種別で往復すること。**種別を足したときに漏れないため。** */
    @Test
    fun `どの種別でも往復する`() {
        val depth = EffectAmount.of(0.25f)
        StoredEffects.NAMES.forEach { name ->
            val vefx = StoredEffects.vefxOf(name, depth)
            val settings = EffectSettings.Default.copy(vefx = vefx)

            assertEquals("name=$name", settings, StoredEffects.of(settings).toDomain())
        }
    }

    @Test
    fun `並べる順に種別が漏れていない`() {
        // 名前 → 型 → 名前 で戻ること。片方だけ足した取りこぼしを見つける。
        StoredEffects.NAMES.forEach { name ->
            assertEquals(name, StoredEffects.nameOf(StoredEffects.vefxOf(name, EffectAmount.Half)))
        }
    }

    /** 手で書き換えられても落とさない。**起動できなくなる方が困る。** */
    @Test
    fun `未知の種別は素通しへ落ちる`() {
        assertEquals(Vefx.Off, StoredEffects.vefxOf("SUPER_REVERB", EffectAmount.Half))
        assertEquals(Vefx.Off, StoredEffects.vefxOf("", EffectAmount.Half))
    }

    @Test
    fun `範囲外の値は丸められる`() {
        val stored = StoredEffects(
            vefx = StoredEffects.VEFX_CHORUS,
            depth = 9f,
            low = 99f,
            hi = -99f,
            filter = -9f,
            intensity = 9f,
        )
        val domain = stored.toDomain()

        assertEquals(EffectAmount.Max, (domain.vefx as Vefx.Chorus).depth)
        assertEquals(GainDb.MAX_ABS_DB, domain.equalizer.low.decibels, 0f)
        assertEquals(-GainDb.MAX_ABS_DB, domain.equalizer.hi.decibels, 0f)
        assertEquals(-1f, domain.filter.value, 0f)
        assertEquals(EffectIntensity.Full, domain.intensity)
    }

    /**
     * **深さを持たない種別へ移っても深さを捨てない。**
     * 捨てると、聴き比べのたびにつまみを合わせ直すことになる。
     */
    @Test
    fun `深さを持たない種別でも既定の深さが残る`() {
        val stored = StoredEffects.of(EffectSettings.Default.copy(vefx = Vefx.EqOnly))

        assertEquals(0.5f, stored.depth, 0f)
    }

    @Test
    fun `既定はすべて素通し`() {
        assertEquals(EffectSettings.Default, StoredEffects().toDomain())
    }
}
