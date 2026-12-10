package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.VefxRack
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 効果設定の保存形（docs/adr/0051、docs/adr/0071 決定7）。
 *
 * **8つの深さを個別に持つ。** 1種類ぶんの深さを持っていた頃の形は読まない
 * （どこへ入れるか決めようがないため）。
 */
class StoredEffectsTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val loud = EffectSettings(
        vefx = EffectMode.Active(
            VefxRack(
                echo = EffectAmount.of(0.7f),
                reverbEx = EffectAmount.of(0.3f),
            ),
        ),
        equalizer = EqualizerSettings(
            low = GainDb.of(6f),
            lowMid = GainDb.of(-3f),
            hiMid = GainDb.of(2f),
            hi = GainDb.of(-9f),
        ),
        filter = FilterPosition.of(-0.4f),
        intensity = EffectIntensity.of(0.8f),
    )

    @Test
    fun `往復して同じ値に戻る`() {
        val restored = StoredEffects.of(loud).toDomain()

        assertEquals(loud.equalizer, restored.equalizer)
        assertEquals(loud.filter.value, restored.filter.value, 1e-4f)
        assertEquals(loud.intensity.value, restored.intensity.value, 1e-4f)

        val rack = restored.vefx.effectiveRack
        assertEquals(0.7f, rack.echo.value, 1e-4f)
        assertEquals(0.3f, rack.reverbEx.value, 1e-4f)
        // 触っていない6つは 0 のまま。
        assertTrue(rack.chorus.isZero)
        assertTrue(rack.gargle.isZero)
    }

    @Test
    fun `JSON を通しても同じ値に戻る`() {
        val encoded = json.encodeToString(StoredEffects.serializer(), StoredEffects.of(loud))
        val restored = json.decodeFromString<StoredEffects>(encoded).toDomain()

        assertEquals(0.7f, restored.vefx.effectiveRack.echo.value, 1e-4f)
        assertEquals(loud.equalizer, restored.equalizer)
    }

    /** 素通しは EQ と Filter も止める（docs/adr/0013・0071 決定5）。 */
    @Test
    fun `素通しは往復しても素通し`() {
        val restored = StoredEffects.of(EffectSettings.Default).toDomain()

        assertTrue(restored.vefx.isBypassed)
        assertTrue(restored.isTransparent)
    }

    /**
     * **素通しに切り替えても深さは残す。**
     * 戻したときに8本を作り直すことになると、聴き比べにならない。
     */
    @Test
    fun `素通しでも深さは残る`() {
        val bypassed = loud.copy(vefx = EffectMode.Bypass(loud.vefx.rack))
        val stored = StoredEffects.of(bypassed)

        assertTrue(stored.bypass)
        assertEquals(0.7f, stored.echo, 1e-4f)
    }

    /** 8つとも 0 の `Active` が `EQ ONLY`（docs/adr/0071 決定5）。 */
    @Test
    fun `EQ ONLY は素通しと区別される`() {
        val eqOnly = loud.copy(vefx = EffectMode.Active(VefxRack.Silent))
        val restored = StoredEffects.of(eqOnly).toDomain()

        assertFalse("素通しになっている", restored.isTransparent)
        assertTrue("深さが残っている", restored.vefx.effectiveRack.isSilent)
    }

    /**
     * **欄が無い JSON でも落ちない。**
     * 既定値付きで読むので、古い版が書いたものは「掛かっていない」になる。
     */
    @Test
    fun `知らない欄があっても落ちない`() {
        val raw = """{"bypass":false,"echo":0.5,"vefx":"CHORUS","depth":0.9}"""
        val restored = json.decodeFromString<StoredEffects>(raw).toDomain()

        assertEquals(0.5f, restored.vefx.effectiveRack.echo.value, 1e-4f)
        // 旧い形の depth は読まない（docs/adr/0071 決定7）。
        assertTrue(restored.vefx.effectiveRack.chorus.isZero)
    }

    @Test
    fun `空の JSON は既定へ落ちる`() {
        val restored = json.decodeFromString<StoredEffects>("{}").toDomain()

        assertEquals(EffectSettings.Default, restored)
    }

    /** 範囲外は各値オブジェクトが丸める。**例外を投げない。** */
    @Test
    fun `範囲外の値は丸められる`() {
        val raw = """{"bypass":false,"echo":9.0,"reverb":-5.0,"low":99.0,"intensity":4.0}"""
        val restored = json.decodeFromString<StoredEffects>(raw).toDomain()

        assertEquals(1f, restored.vefx.effectiveRack.echo.value, 1e-4f)
        assertEquals(0f, restored.vefx.effectiveRack.reverb.value, 1e-4f)
        assertEquals(GainDb.MAX_ABS_DB, restored.equalizer.low.decibels, 1e-4f)
        assertEquals(1f, restored.intensity.value, 1e-4f)
    }
}
