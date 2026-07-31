package com.mixednuts.nutplayer.data.preference.model

import com.mixednuts.nutplayer.domain.audio.AudioEffect
import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig
import com.mixednuts.nutplayer.domain.audio.EqualizerBand
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.ReverbPreset
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 保存形式。domain の sealed interface をそのまま直列化すると
 * ポリモーフィック設定が必要になり、将来の種別追加で互換が壊れやすい。
 * 保存用の平坦な型を分けて持つ。
 */
@Serializable
data class AudioEffectConfigPayload(
    @SerialName("equalizer") val equalizer: EqualizerPayload? = null,
    @SerialName("bass_boost_permille") val bassBoostPermille: Int? = null,
    @SerialName("reverb_preset") val reverbPreset: String? = null,
)

@Serializable
data class EqualizerPayload(
    @SerialName("enabled") val enabled: Boolean = false,
    @SerialName("preset_name") val presetName: String? = null,
    @SerialName("bands") val bands: List<EqualizerBandPayload> = emptyList(),
)

@Serializable
data class EqualizerBandPayload(
    @SerialName("center_hz") val centerFrequencyHz: Int,
    @SerialName("gain_millibel") val gainMillibel: Int,
)

fun AudioEffectConfig.toPayload(): AudioEffectConfigPayload {
    val equalizer = effects.filterIsInstance<AudioEffect.Equalizer>().firstOrNull()
    val bassBoost = effects.filterIsInstance<AudioEffect.BassBoost>().firstOrNull()
    val reverb = effects.filterIsInstance<AudioEffect.Reverb>().firstOrNull()
    return AudioEffectConfigPayload(
        equalizer = equalizer?.settings?.let { settings ->
            EqualizerPayload(
                enabled = settings.enabled,
                presetName = settings.presetName,
                bands = settings.bands.map {
                    EqualizerBandPayload(it.centerFrequencyHz, it.gainMillibel)
                },
            )
        },
        bassBoostPermille = bassBoost?.strengthPermille,
        reverbPreset = reverb?.preset?.name,
    )
}

fun AudioEffectConfigPayload.toDomain(): AudioEffectConfig {
    val effects = buildList {
        equalizer?.let { payload ->
            add(
                AudioEffect.Equalizer(
                    EqualizerSettings(
                        enabled = payload.enabled,
                        bands = payload.bands.map {
                            EqualizerBand(it.centerFrequencyHz, it.gainMillibel)
                        },
                        presetName = payload.presetName,
                    ),
                ),
            )
        }
        bassBoostPermille?.let { add(AudioEffect.BassBoost(it)) }
        reverbPreset?.let { name ->
            val preset = ReverbPreset.entries.firstOrNull { it.name == name }
            if (preset != null) add(AudioEffect.Reverb(preset))
        }
    }
    return AudioEffectConfig(effects)
}
