package com.mixednuts.nutplayer.data.preference.model

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.Vefx
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectSettingsPayloadTest {

    private fun settings(vefx: Vefx) = EffectSettings(
        vefx = vefx,
        equalizer = EqualizerSettings(
            low = GainDb.of(3f),
            lowMid = GainDb.of(-1.5f),
            hiMid = GainDb.of(0f),
            hi = GainDb.of(6f),
        ),
        filter = FilterPosition.of(-0.4f),
        intensity = EffectIntensity.of(0.8f),
    )

    @Test
    fun `VEFX 全種別で往復が恒等になる`() {
        val depth = EffectAmount.of(0.6f)
        val all = listOf(
            Vefx.Off,
            Vefx.EqOnly,
            Vefx.Chorus(depth),
            Vefx.Flanger(depth),
            Vefx.Distortion(depth),
            Vefx.Compressor(depth),
            Vefx.Gargle(depth),
        )

        all.forEach { vefx ->
            val original = settings(vefx)
            assertEquals("$vefx で往復しない", original, original.toPayload().toDomain())
        }
    }

    @Test
    fun `未知の VEFX は OFF に落ちるが他の設定は保持される`() {
        // 将来 ECHO を保存した端末から旧版へ戻したときに EQ 設定まで消さない（前方互換）。
        val payload = settings(Vefx.Chorus(EffectAmount.Half)).toPayload().copy(vefx = "ECHO")

        val restored = payload.toDomain()

        assertEquals(Vefx.Off, restored.vefx)
        assertEquals(GainDb.of(3f), restored.equalizer.low)
        assertEquals(GainDb.of(6f), restored.equalizer.hi)
        assertEquals(FilterPosition.of(-0.4f), restored.filter)
        assertEquals(EffectIntensity.of(0.8f), restored.intensity)
    }

    @Test
    fun `範囲外の値はクランプされる`() {
        val payload = EffectSettingsPayload(
            schema = EffectSettingsPayload.SCHEMA_VERSION,
            vefx = EffectSettingsPayload.VEFX_CHORUS,
            vefxDepth = 9f,
            eqLowDb = 999f,
            eqHiDb = -999f,
            filter = -5f,
            intensity = 3f,
        )

        val restored = payload.toDomain()

        assertEquals(EffectAmount.Max, (restored.vefx as Vefx.Chorus).depth)
        assertEquals(GainDb.of(GainDb.MAX_ABS_DB), restored.equalizer.low)
        assertEquals(GainDb.of(-GainDb.MAX_ABS_DB), restored.equalizer.hi)
        assertEquals(FilterPosition.of(-1f), restored.filter)
        assertEquals(EffectIntensity.Full, restored.intensity)
    }

    @Test
    fun `既定値だけの payload は Default と一致する`() {
        assertEquals(
            EffectSettings.Default,
            EffectSettingsPayload(schema = EffectSettingsPayload.SCHEMA_VERSION).toDomain(),
        )
    }

    @Test
    fun `schema は既定値を持たず必ず書き出される`() {
        // 既定値があると kotlinx.serialization が省略し、
        // 古いデータが現行スキーマとして通ってしまう（実機で発覚）。
        val json = Json.encodeToString(
            EffectSettingsPayload.serializer(),
            EffectSettings.Default.toPayload(),
        )

        assertTrue("schema が保存されていない: \$json", json.contains("\"schema\""))
    }

    @Test
    fun `schema が欠けた JSON は復号に失敗する`() {
        // 復号側は runCatching で受けて Default に落とす（AudioEffectDataStore）。
        val json = """{"vefx":"EQ_ONLY","eq_low_db":10.6}"""

        assertThrows(Exception::class.java) {
            Json.decodeFromString(EffectSettingsPayload.serializer(), json)
        }
    }
}
