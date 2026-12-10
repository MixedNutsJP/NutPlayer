package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.GainDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectPresetsTest {

    @Test
    fun `フラットは既定設定と一致する`() {
        val flat = EffectPresets.all.first { it.label == "フラット" }

        assertEquals(EffectSettings.Default, flat.settings)
    }

    @Test
    fun `全プリセットのゲインが範囲内にある`() {
        EffectPresets.all.forEach { preset ->
            val bands = preset.settings.equalizer
            listOf(bands.low, bands.lowMid, bands.hiMid, bands.hi).forEach { gain ->
                assertTrue(
                    "${preset.label} のゲインが範囲外",
                    gain.decibels in -GainDb.MAX_ABS_DB..GainDb.MAX_ABS_DB,
                )
            }
        }
    }

    @Test
    fun `フラット以外は EQ が効く選択になっている`() {
        // Off は EQ もバイパスする定義なので、EQ を持つプリセットで選んではいけない。
        EffectPresets.all.filter { !it.settings.equalizer.isFlat }.forEach { preset ->
            assertTrue(
                "${preset.label} が Off になっていて EQ が効かない",
                !preset.settings.vefx.isBypassed,
            )
        }
    }

    @Test
    fun `現在値からプリセット名を引ける`() {
        EffectPresets.all.forEach { preset ->
            assertEquals(preset.label, EffectPresets.labelFor(preset.settings))
        }
    }

    @Test
    fun `どのプリセットとも一致しなければカスタムになる`() {
        val custom = EffectSettings.Default.copy(
            equalizer = EffectSettings.Default.equalizer.copy(low = GainDb.of(7.5f)),
        )

        assertEquals(EffectPresets.CUSTOM_LABEL, EffectPresets.labelFor(custom))
    }

    /**
     * 1本を差し替えても他の7本は動かない（docs/adr/0071 決定2）。
     *
     * **8種類が同時に掛かる**ので、ここが崩れると
     * 「片方を上げたら片方が消える」になる。
     */
    @Test
    fun `深さの差し替えは種別ごとに独立する`() {
        val half = com.mixednuts.nutplayer.domain.audio.EffectAmount.Half

        VefxKind.entries.forEach { kind ->
            val rack = kind.applyTo(com.mixednuts.nutplayer.domain.audio.VefxRack.Silent, half)

            assertEquals("$kind が入っていない", half, kind.depthOf(rack))
            VefxKind.entries.filter { it != kind }.forEach { other ->
                assertEquals("$kind を入れたら $other まで動いた", 0f, other.depthOf(rack).value, 1e-6f)
            }
        }
    }
}
