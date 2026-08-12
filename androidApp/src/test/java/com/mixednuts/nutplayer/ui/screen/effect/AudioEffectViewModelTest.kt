package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import com.mixednuts.nutplayer.playback.effect.EffectSettingsBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private class RecordingRepository : AudioEffectRepository {
    val settings = MutableStateFlow(EffectSettings.Default)
    override fun observeSettings(): Flow<EffectSettings> = settings
    override suspend fun update(settings: EffectSettings) {
        this.settings.value = settings
    }
}

/**
 * リセットの規則（docs/03-detailed-design.md §6）。
 *
 * 実機でのタップ確認が取りづらい分岐なので、ここで固定する。
 */
class AudioEffectViewModelTest {

    private val repository = RecordingRepository()
    private val bus = EffectSettingsBus()

    private fun viewModel(scope: CoroutineScope) =
        AudioEffectViewModel(repository, bus, scope)

    private val boostedEqualizer = EqualizerSettings.Flat.copy(low = GainDb.of(9f))

    @Test
    fun `FX リセットは EQ を残し Filter と効果量だけ戻す`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        bus.publish(
            EffectSettings(
                vefx = Vefx.Chorus(EffectAmount.Max),
                equalizer = boostedEqualizer,
                filter = FilterPosition.of(-0.7f),
                intensity = EffectIntensity.of(0.4f),
            ),
        )
        val model = viewModel(scope)

        model.onResetFx()

        val settings = model.state.value.settings
        assertEquals("EQ まで消えた", boostedEqualizer, settings.equalizer)
        assertEquals(FilterPosition.Bypass, settings.filter)
        assertEquals(EffectIntensity.Full, settings.intensity)
        assertEquals("保存されていない", settings, repository.settings.value)
    }

    @Test
    fun `EQ が効いているときの FX リセットは EQ ONLY に落とす`() = runTest {
        // Off は EQ と Filter もバイパスする定義なので、ここで Off にすると
        // 「EQ は残す」と言いながら EQ が黙る。
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        bus.publish(
            EffectSettings.Default.copy(
                vefx = Vefx.Distortion(EffectAmount.Max),
                equalizer = boostedEqualizer,
            ),
        )
        val model = viewModel(scope)

        model.onResetFx()

        assertEquals(Vefx.EqOnly, model.state.value.settings.vefx)
    }

    @Test
    fun `EQ がフラットなときの FX リセットは完全な素通しに戻す`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        bus.publish(EffectSettings.Default.copy(vefx = Vefx.Gargle(EffectAmount.Max)))
        val model = viewModel(scope)

        model.onResetFx()

        assertEquals(EffectSettings.Default, model.state.value.settings)
    }

    @Test
    fun `EQ リセットは VEFX と Filter を触らない`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val vefx = Vefx.Flanger(EffectAmount.Half)
        bus.publish(
            EffectSettings(
                vefx = vefx,
                equalizer = boostedEqualizer,
                filter = FilterPosition.of(0.6f),
                intensity = EffectIntensity.of(0.5f),
            ),
        )
        val model = viewModel(scope)

        model.onResetEqualizer()

        val settings = model.state.value.settings
        assertEquals(EqualizerSettings.Flat, settings.equalizer)
        assertEquals(vefx, settings.vefx)
        assertEquals(FilterPosition.of(0.6f), settings.filter)
        assertEquals(EffectIntensity.of(0.5f), settings.intensity)
    }

    @Test
    fun `効果量を動かしても EQ ONLY へ引き上げない`() = runTest {
        // 効果量は「何かを効かせる」操作ではない。ここで引き上げると
        // 何も設定していないのに加工中の表示になる（docs/adr/0014）。
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val model = viewModel(scope)

        model.onIntensityChange(0.5f)

        assertEquals(Vefx.Off, model.state.value.settings.vefx)
        assertEquals(EffectIntensity.of(0.5f), model.state.value.settings.intensity)
    }

    @Test
    fun `EQ を触ると EQ ONLY へ引き上げる`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val model = viewModel(scope)

        model.onBandChange(EqualizerBandId.LOW, 6f)

        assertEquals(Vefx.EqOnly, model.state.value.settings.vefx)
    }
}
