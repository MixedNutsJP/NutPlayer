package com.mixednuts.nutplayer.ui.screen.effect

import androidx.lifecycle.ViewModel
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import com.mixednuts.nutplayer.domain.repository.AudioEffectRepository
import com.mixednuts.nutplayer.playback.effect.EffectSettingsBus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AudioEffectUiState(
    val settings: EffectSettings = EffectSettings.Default,
    /**
     * 直前に触った深さ。種別を切り替えても値を保つために UI が覚えておく。
     * **保存すべき設定ではない**ので EffectSettings には入れない。
     */
    val lastDepth: EffectAmount = EffectAmount.Half,
) {
    val kind: VefxKind get() = settings.vefx.toKind()

    val depth: EffectAmount
        get() = (settings.vefx as? Vefx.Modulated)?.depth ?: lastDepth

    val presetLabel: String get() = EffectPresets.labelFor(settings)
}

/**
 * エフェクト設定の画面。
 *
 * **保存は確定時、音への反映は即時**の二段構え。
 * ドラッグ中に毎フレーム DataStore へ書くと無駄が大きいが、
 * 音が指の動きに追従しないのは操作感として受け入れられない。
 */
@HiltViewModel
class AudioEffectViewModel @Inject constructor(
    private val repository: AudioEffectRepository,
    private val bus: EffectSettingsBus,
    /**
     * 保存を viewModelScope で走らせると、書き込み中に画面を閉じた瞬間に
     * **コルーチンごとキャンセルされて設定が消える**。永続化は画面の寿命と切り離す。
     */
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /**
     * 初期値はバスから**同期的に**取る。
     *
     * Repository を await して埋めると、読み込みが返る前にスライダーを触った瞬間に
     * 既定値を土台にした設定が保存され、**保存済みの値が消える**。
     * バスは起動直後から現在値を持っているのでこの競合が起きない。
     */
    private val uiState = MutableStateFlow(AudioEffectUiState(settings = bus.current()))
    val state: StateFlow<AudioEffectUiState> = uiState.asStateFlow()

    fun onKindSelected(kind: VefxKind) {
        applyLive { current ->
            current.copy(settings = current.settings.copy(vefx = kind.toVefx(current.depth)))
        }
        persist()
    }

    fun onDepthChange(value: Float) {
        val depth = EffectAmount.of(value)
        applyLive { current ->
            val vefx = current.settings.vefx
            current.copy(
                settings = if (vefx is Vefx.Modulated) {
                    current.settings.copy(vefx = current.kind.toVefx(depth))
                } else {
                    current.settings
                },
                lastDepth = depth,
            )
        }
    }

    fun onBandChange(band: EqualizerBandId, decibels: Float) {
        val gain = GainDb.of(decibels)
        applyLive { current ->
            val equalizer = current.settings.equalizer
            current.copy(
                settings = current.settings.engageTone().copy(
                    equalizer = when (band) {
                        EqualizerBandId.LOW -> equalizer.copy(low = gain)
                        EqualizerBandId.LOW_MID -> equalizer.copy(lowMid = gain)
                        EqualizerBandId.HI_MID -> equalizer.copy(hiMid = gain)
                        EqualizerBandId.HI -> equalizer.copy(hi = gain)
                    },
                ),
            )
        }
    }

    fun onFilterChange(value: Float) {
        applyLive { current ->
            current.copy(
                settings = current.settings.engageTone()
                    .copy(filter = FilterPosition.of(value)),
            )
        }
    }

    /**
     * トーンを触ったら EQ ONLY へ引き上げる。
     *
     * [Vefx.Off] は EQ と Filter もバイパスする定義なので、既定状態のまま
     * スライダーを動かすと**何も起きない死んだ操作**になってしまう。
     * つまみを動かす＝効かせたい、と解釈する。
     * 素の音に戻したいときは OFF を明示的に選び直せばよい。
     */
    private fun EffectSettings.engageTone(): EffectSettings =
        if (vefx == Vefx.Off) copy(vefx = Vefx.EqOnly) else this

    /**
     * 効果量。**出力音量ではない**ので [EffectSettings.engageTone] は掛けない。
     *
     * EQ も VEFX もフラットなまま効果量だけ動かしても音は変わらないが、
     * それは正しい。ここで `EqOnly` へ引き上げると、
     * **何も設定していないのに「加工中」の表示になる**（docs/adr/0014）。
     */
    fun onIntensityChange(value: Float) {
        applyLive { current ->
            current.copy(settings = current.settings.copy(intensity = EffectIntensity.of(value)))
        }
    }

    fun onPresetSelected(preset: EffectPreset) {
        applyLive { current -> current.copy(settings = preset.settings) }
        persist()
    }

    /** イコライザだけを 0 dB へ。VEFX と Filter は触らない。 */
    fun onResetEqualizer() {
        applyLive { current ->
            current.copy(settings = current.settings.copy(equalizer = EqualizerSettings.Flat))
        }
        persist()
    }

    /**
     * FX 側（VEFX / 深さ / Filter / 効果量）だけを既定値へ。**EQ の設定は保持する。**
     *
     * 保持するのに [Vefx.Off] へ落とさないのが要点。
     * `Off` は EQ と Filter もバイパスする定義なので、EQ が効いている状態で `Off` にすると
     * **「EQ は残す」と言いながら EQ が黙る**。フラットでなければ `EqOnly` に落とす。
     */
    fun onResetFx() {
        applyLive { current ->
            val equalizer = current.settings.equalizer
            current.copy(
                settings = EffectSettings.Default.copy(
                    vefx = if (equalizer.isFlat) Vefx.Off else Vefx.EqOnly,
                    equalizer = equalizer,
                ),
                lastDepth = EffectAmount.Half,
            )
        }
        persist()
    }

    /** スライダーを離したとき。ドラッグ中は書かない。 */
    fun onEditFinished() {
        persist()
    }

    /**
     * UiState を更新し、**同時にバスへ publish して音へ即反映**する。
     * バスは保存を待たない。
     */
    private fun applyLive(transform: (AudioEffectUiState) -> AudioEffectUiState) {
        uiState.update { current ->
            val next = transform(current)
            bus.publish(next.settings)
            next
        }
    }

    private fun persist() {
        val settings = uiState.value.settings
        appScope.launch { repository.update(settings) }
    }
}

enum class EqualizerBandId { LOW, LOW_MID, HI_MID, HI }
