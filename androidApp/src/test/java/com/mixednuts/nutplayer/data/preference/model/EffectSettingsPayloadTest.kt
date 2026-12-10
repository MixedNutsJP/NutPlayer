package com.mixednuts.nutplayer.data.preference.model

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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 保存形式（docs/05-data-model.md §7、docs/adr/0071 決定7）。
 *
 * **8つの深さを個別に持つ。** 1種類ぶんの深さを持っていた形は読まない
 * （どこへ入れるか決めようがないため、版を上げて捨てる）。
 */
class EffectSettingsPayloadTest {

    private fun settings(vefx: EffectMode) = EffectSettings(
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

    /** 1種類ずつ、8つとも往復すること。**足したときにここで漏れが出る。** */
    @Test
    fun `VEFX 8 種別それぞれで往復が恒等になる`() {
        val depth = EffectAmount.of(0.6f)
        val racks = listOf(
            VefxRack(echo = depth),
            VefxRack(reverb = depth),
            VefxRack(compressor = depth),
            VefxRack(reverbEx = depth),
            VefxRack(chorus = depth),
            VefxRack(flanger = depth),
            VefxRack(gargle = depth),
            VefxRack(distortion = depth),
        )

        racks.forEach { rack ->
            val original = settings(EffectMode.Active(rack))
            assertEquals("$rack で往復しない", original, original.toPayload().toDomain())
        }
    }

    /** **8つ同時でも往復する**（docs/adr/0071 決定2）。 */
    @Test
    fun `8 つ同時でも往復が恒等になる`() {
        val all = VefxRack(
            echo = EffectAmount.of(0.1f),
            reverb = EffectAmount.of(0.2f),
            compressor = EffectAmount.of(0.3f),
            reverbEx = EffectAmount.of(0.4f),
            chorus = EffectAmount.of(0.5f),
            flanger = EffectAmount.of(0.6f),
            gargle = EffectAmount.of(0.7f),
            distortion = EffectAmount.of(0.8f),
        )
        val original = settings(EffectMode.Active(all))

        assertEquals(original, original.toPayload().toDomain())
    }

    /** 素通しと「8つとも 0」は**別物**（docs/adr/0071 決定5）。 */
    @Test
    fun `素通しと EQ ONLY は往復で取り違えない`() {
        val bypassed = settings(EffectMode.Bypass()).toPayload().toDomain()
        val eqOnly = settings(EffectMode.Active(VefxRack.Silent)).toPayload().toDomain()

        assertTrue(bypassed.isTransparent)
        assertFalse(eqOnly.isTransparent)
    }

    /**
     * **素通しでも深さは残す。**
     * 戻したときに8本を合わせ直すことになると、A/B 比較の用を成さない。
     */
    @Test
    fun `素通しでも深さは残る`() {
        val rack = VefxRack(echo = EffectAmount.of(0.7f))
        val restored = settings(EffectMode.Bypass(rack)).toPayload().toDomain()

        assertTrue(restored.isTransparent)
        assertEquals(EffectAmount.of(0.7f), restored.vefx.rack.echo)
    }

    @Test
    fun `範囲外の値はクランプされる`() {
        val payload = EffectSettingsPayload(
            schema = EffectSettingsPayload.SCHEMA_VERSION,
            bypass = false,
            chorus = 9f,
            reverb = -5f,
            eqLowDb = 999f,
            eqHiDb = -999f,
            filter = -5f,
            intensity = 3f,
        )

        val restored = payload.toDomain()

        assertEquals(EffectAmount.Max, restored.vefx.effectiveRack.chorus)
        assertEquals(EffectAmount.Zero, restored.vefx.effectiveRack.reverb)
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

        assertTrue("schema が保存されていない: $json", json.contains("\"schema\""))
    }

    @Test
    fun `schema が欠けた JSON は復号に失敗する`() {
        // 復号側は runCatching で受けて Default に落とす（AudioEffectDataStore）。
        val json = """{"vefx":"EQ_ONLY","eq_low_db":10.6}"""

        assertThrows(Exception::class.java) {
            Json.decodeFromString(EffectSettingsPayload.serializer(), json)
        }
    }

    /**
     * 旧い版（schema 3）の形は**読まない**（docs/adr/0071 決定7）。
     *
     * 版が違えば復号側（`AudioEffectDataStore`）が既定へ落とす。
     * ここで見るのは「旧い欄が残っていても新しい欄に化けない」こと。
     */
    @Test
    fun `旧い版の深さは引き継がれない`() {
        val json = """{"schema":4,"bypass":false,"vefx":"CHORUS","vefx_depth":0.9}"""
        val restored = Json { ignoreUnknownKeys = true }
            .decodeFromString(EffectSettingsPayload.serializer(), json)
            .toDomain()

        assertTrue("旧い深さが入り込んでいる", restored.vefx.effectiveRack.isSilent)
    }
}
