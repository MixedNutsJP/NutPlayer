package com.mixednuts.nutplayer.playback.effect

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private class FakeAudioEffectRepository : AudioEffectRepository {
    val settings = MutableStateFlow(EffectSettings.Default)
    override fun observeSettings(): Flow<EffectSettings> = settings
    override suspend fun update(settings: EffectSettings) {
        this.settings.value = settings
    }
}

class EffectSettingsApplierTest {

    private val repository = FakeAudioEffectRepository()
    private val bus = EffectSettingsBus()

    @Test
    fun `購読前は既定値を返す`() {
        assertEquals(EffectSettings.Default, bus.current())
    }

    @Test
    fun `Repository の変化がバスに載る`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        EffectSettingsApplier(repository, bus, scope).start()

        val updated = EffectSettings.Default.copy(vefx = EffectMode.Active(VefxRack(chorus = EffectAmount.Half)))
        repository.update(updated)

        assertEquals(updated, bus.current())
        scope.cancel()
    }

    @Test
    fun `連続して流しても最後の値が読める`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        EffectSettingsApplier(repository, bus, scope).start()

        repeat(100) { index ->
            repository.update(
                EffectSettings.Default.copy(
                    vefx = EffectMode.Active(VefxRack(gargle = EffectAmount.of(index / 100f))),
                ),
            )
        }

        assertEquals(EffectAmount.of(0.99f), bus.current().vefx.effectiveRack.gargle)
        scope.cancel()
    }
}
