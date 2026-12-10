package com.mixednuts.nutplayer.desktop.ui.effect

import com.mixednuts.nutplayer.desktop.audio.EffectControl
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [EffectPresenter] の検証（docs/adr/0051）。
 *
 * 見たいのは**戻し方**。Android 版（`AudioEffectViewModel`）と同じ分け方にしてある。
 * 特に「FX を戻すと EQ が黙る」を作らないこと。
 */
class EffectPresenterTest {

    private val boosted = EqualizerSettings(
        low = GainDb.of(6f),
        lowMid = GainDb.Flat,
        hiMid = GainDb.Flat,
        hi = GainDb.of(-3f),
    )

    @Test
    fun `EQ をフラットに戻しても FX 側は残る`() {
        val control = FakeControl(
            EffectSettings(
                vefx = EffectMode.Active(VefxRack(chorus = EffectAmount.of(0.8f))),
                equalizer = boosted,
                filter = FilterPosition.of(0.5f),
                intensity = EffectIntensity.of(0.6f),
            ),
        )

        EffectPresenter(control).resetEqualizer()

        val result = control.effects.value
        assertEquals(EqualizerSettings.Flat, result.equalizer)
        assertEquals(0.8f, result.vefx.effectiveRack.chorus.value, 0.001f)
        assertEquals(0.5f, result.filter.value, 0.001f)
        assertEquals(0.6f, result.intensity.value, 0.001f)
    }

    @Test
    fun `FX を戻すと VEFX と Filter と効果量が既定へ`() {
        val control = FakeControl(
            EffectSettings(
                vefx = EffectMode.Active(VefxRack(gargle = EffectAmount.Max)),
                equalizer = EqualizerSettings.Flat,
                filter = FilterPosition.of(-0.7f),
                intensity = EffectIntensity.of(0.3f),
            ),
        )

        EffectPresenter(control).resetFx()

        assertEquals(EffectSettings.Default, control.effects.value)
    }

    /**
     * **ここが要点。** `EffectMode.Bypass` は EQ と Filter もバイパスする定義なので、
     * EQ が効いている状態で落とすと「EQ は残す」と言いながら EQ が黙る。
     */
    @Test
    fun `EQ が効いているときは素通しへ落とさない`() {
        val control = FakeControl(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(VefxRack(distortion = EffectAmount.Max)),
                equalizer = boosted,
            ),
        )

        EffectPresenter(control).resetFx()

        val result = control.effects.value
        // 8つとも 0 の Active ＝ EQ ONLY（docs/adr/0071 決定5）。
        assertEquals(EffectMode.Active(VefxRack.Silent), result.vefx)
        assertEquals(boosted, result.equalizer)
        assertTrue(result.filter.isBypass)
    }

    @Test
    fun `EQ がフラットなら素通しへ落とす`() {
        val control = FakeControl(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(VefxRack(flanger = EffectAmount.Max)),
            ),
        )

        EffectPresenter(control).resetFx()

        assertTrue(control.effects.value.vefx.isBypassed)
    }

    /**
     * **1本を動かしても他の7本は動かない**（docs/adr/0071 決定2）。
     *
     * 同時に掛かるので、ここが崩れると「片方を上げたら片方が消える」になる。
     */
    @Test
    fun `深さは種別ごとに独立して動く`() {
        val control = FakeControl(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(VefxRack(echo = EffectAmount.of(0.4f))),
            ),
        )
        val presenter = EffectPresenter(control)

        presenter.setDepth(VefxKind.REVERB, 0.9f)

        val rack = control.effects.value.vefx.rack
        assertEquals(0.4f, rack.echo.value, 0.001f)
        assertEquals(0.9f, rack.reverb.value, 0.001f)
    }

    /**
     * **深さを動かしたら素通しを解く。**
     * 解かないと「動かしているのに音が変わらない」状態になる。
     */
    @Test
    fun `素通し中に深さを動かすと素通しが解ける`() {
        val control = FakeControl(EffectSettings.Default)
        val presenter = EffectPresenter(control)

        presenter.setDepth(VefxKind.CHORUS, 0.5f)

        assertEquals(
            EffectMode.Active(VefxRack(chorus = EffectAmount.of(0.5f))),
            control.effects.value.vefx,
        )
    }

    /** 素通しに切り替えても深さは残る（戻したときに作り直さずに済む）。 */
    @Test
    fun `素通しにしても深さは残る`() {
        val control = FakeControl(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(VefxRack(gargle = EffectAmount.Max)),
            ),
        )
        val presenter = EffectPresenter(control)

        presenter.setBypass(true)
        assertTrue(control.effects.value.vefx.isBypassed)

        presenter.setBypass(false)
        assertEquals(EffectAmount.Max, control.effects.value.vefx.rack.gargle)
    }

    /** 8つとも 0 にする。**素通しとは別物**（docs/adr/0071 決定5）。 */
    @Test
    fun `全部 0 にしても素通しにはならない`() {
        val control = FakeControl(
            EffectSettings.Default.copy(
                vefx = EffectMode.Active(VefxRack(echo = EffectAmount.Max)),
                equalizer = boosted,
            ),
        )

        EffectPresenter(control).clearVefx()

        val result = control.effects.value
        assertEquals(EffectMode.Active(VefxRack.Silent), result.vefx)
        // EQ は効いたまま。素通しに落とすと EQ まで黙る。
        assertEquals(boosted, result.equalizer)
    }

    @Test
    fun `バンドごとに独立して変えられる`() {
        val control = FakeControl(EffectSettings.Default)
        val presenter = EffectPresenter(control)

        presenter.setBand(EqualizerBand.HI_MID, 4f)

        val equalizer = control.effects.value.equalizer
        assertEquals(4f, equalizer.hiMid.decibels, 0.001f)
        assertEquals(GainDb.Flat, equalizer.low)
        assertEquals(GainDb.Flat, equalizer.lowMid)
        assertEquals(GainDb.Flat, equalizer.hi)
    }

    private class FakeControl(initial: EffectSettings) : EffectControl {
        private val _effects = MutableStateFlow(initial)
        override val effects: StateFlow<EffectSettings> = _effects.asStateFlow()
        override val effectsApply: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

        override fun setEffects(settings: EffectSettings) {
            _effects.value = settings
        }
    }
}
