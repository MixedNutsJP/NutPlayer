package com.mixednuts.nutplayer.domain.audio

/**
 * イコライザの1バンド。
 *
 * ゲインの単位はミリベル (1/100 dB)。android.media.audiofx.Equalizer の
 * setBandLevel がこの単位のため、OS のエフェクトを使う実装で変換が不要になる
 * （docs/adr/0009 補足）。
 */
data class EqualizerBand(
    val centerFrequencyHz: Int,
    val gainMillibel: Int,
)

data class EqualizerSettings(
    val enabled: Boolean,
    val bands: List<EqualizerBand>,
    val presetName: String?,
) {
    companion object {
        val Disabled: EqualizerSettings =
            EqualizerSettings(enabled = false, bands = emptyList(), presetName = null)
    }
}

enum class ReverbPreset {
    NONE, SMALL_ROOM, MEDIUM_ROOM, LARGE_ROOM, MEDIUM_HALL, LARGE_HALL, PLATE
}

sealed interface AudioEffect {

    data class Equalizer(val settings: EqualizerSettings) : AudioEffect

    /** 0..1000。android.media.audiofx.BassBoost の強度レンジに合わせる。 */
    data class BassBoost(val strengthPermille: Int) : AudioEffect

    data class Reverb(val preset: ReverbPreset) : AudioEffect
}

/**
 * エフェクト設定一式。
 *
 * v1 では保存と読み出しのみを行い、再生には反映しない。実装方式（OS の AudioEffect か
 * Media3 の AudioProcessor か）を決めずに構造だけ先に確保するため（docs/adr/0009）。
 */
data class AudioEffectConfig(val effects: List<AudioEffect>) {

    val equalizer: EqualizerSettings
        get() = effects.filterIsInstance<AudioEffect.Equalizer>()
            .firstOrNull()?.settings ?: EqualizerSettings.Disabled

    companion object {
        val Disabled: AudioEffectConfig = AudioEffectConfig(effects = emptyList())
    }
}
