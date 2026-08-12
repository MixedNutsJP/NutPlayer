package com.mixednuts.nutplayer.desktop.ui.effect

import com.mixednuts.nutplayer.desktop.audio.EffectControl
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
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
                vefx = Vefx.Chorus(EffectAmount.of(0.8f)),
                equalizer = boosted,
                filter = FilterPosition.of(0.5f),
                intensity = EffectIntensity.of(0.6f),
            ),
        )

        EffectPresenter(control).resetEqualizer()

        val result = control.effects.value
        assertEquals(EqualizerSettings.Flat, result.equalizer)
        assertEquals(Vefx.Chorus(EffectAmount.of(0.8f)), result.vefx)
        assertEquals(0.5f, result.filter.value, 0.001f)
        assertEquals(0.6f, result.intensity.value, 0.001f)
    }

    @Test
    fun `FX を戻すと VEFX と Filter と効果量が既定へ`() {
        val control = FakeControl(
            EffectSettings(
                vefx = Vefx.Gargle(EffectAmount.Max),
                equalizer = EqualizerSettings.Flat,
                filter = FilterPosition.of(-0.7f),
                intensity = EffectIntensity.of(0.3f),
            ),
        )

        EffectPresenter(control).resetFx()

        assertEquals(EffectSettings.Default, control.effects.value)
    }

    /**
     * **ここが要点。** `Vefx.Off` は EQ と Filter もバイパスする定義なので、
     * EQ が効いている状態で `Off` にすると「EQ は残す」と言いながら EQ が黙る。
     */
    @Test
    fun `EQ が効いているときは素通しへ落とさない`() {
        val control = FakeControl(
            EffectSettings.Default.copy(vefx = Vefx.Distortion(EffectAmount.Max), equalizer = boosted),
        )

        EffectPresenter(control).resetFx()

        val result = control.effects.value
        assertEquals(Vefx.EqOnly, result.vefx)
        assertEquals(boosted, result.equalizer)
        assertTrue(result.filter.isBypass)
    }

    @Test
    fun `EQ がフラットなら素通しへ落とす`() {
        val control = FakeControl(EffectSettings.Default.copy(vefx = Vefx.Flanger(EffectAmount.Max)))

        EffectPresenter(control).resetFx()

        assertEquals(Vefx.Off, control.effects.value.vefx)
    }

    /** 深さを持たない種別のときは何も起きない。**例外を投げない。** */
    @Test
    fun `深さを持たない種別で深さを変えても何も起きない`() {
        val control = FakeControl(EffectSettings.Default)

        EffectPresenter(control).setDepth(0.9f)

        assertEquals(EffectSettings.Default, control.effects.value)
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
