package com.mixednuts.nutplayer.ui.screen.effect

import androidx.lifecycle.ViewModel
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack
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
) {
    /**
     * つまみの位置（docs/adr/0071 決定4）。
     *
     * **素通し中も覚えている。** 落とすと、戻したときに8本を合わせ直すことになる。
     */
    val rack: VefxRack get() = settings.vefx.rack

    /** まるごと素通しか。**EQ と Filter も止まる**（docs/adr/0013）。 */
    val isBypassed: Boolean get() = settings.vefx.isBypassed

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

    /**
     * まるごと素通しにするか（docs/adr/0071 決定5）。
     *
     * **深さは持ち越す。** 戻したときに同じ音になる。
     */
    fun onBypassToggled(bypass: Boolean) {
        applyLive { current ->
            val rack = current.settings.vefx.rack
            current.copy(
                settings = current.settings.copy(
                    vefx = if (bypass) EffectMode.Bypass(rack) else EffectMode.Active(rack),
                ),
            )
        }
        persist()
    }

    /**
     * 1種類の深さを変える（docs/adr/0071 決定2・4）。
     *
     * **他の7つはそのまま。** 8種類は同時に掛かるので、
     * 1本を動かしても他が消えてはいけない。
     *
     * **深さを動かしたら素通しを解く。** 素通しのままつまみだけ動くと、
     * 「動かしているのに音が変わらない」状態になる。
     */
    fun onDepthChange(kind: VefxKind, value: Float) {
        val depth = EffectAmount.of(value)
        applyLive { current ->
            current.copy(
                settings = current.settings.copy(
                    vefx = EffectMode.Active(kind.applyTo(current.settings.vefx.rack, depth)),
                ),
            )
        }
    }

    /** 8つとも 0 にする。**`EQ ONLY` はこれ**（docs/adr/0071 決定5）。 */
    fun onClearVefx() {
        applyLive { current ->
            current.copy(settings = current.settings.copy(vefx = EffectMode.Active(VefxRack.Silent)))
        }
        persist()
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
     * [EffectMode.Bypass] は EQ と Filter もバイパスする定義なので、既定状態のまま
     * スライダーを動かすと**何も起きない死んだ操作**になってしまう。
     * つまみを動かす＝効かせたい、と解釈する。
     * 素の音に戻したいときは素通しを明示的に選び直せばよい。
     *
     * **深さは持ち越す**（docs/adr/0071 決定5）。
     */
    private fun EffectSettings.engageTone(): EffectSettings =
        if (vefx.isBypassed) copy(vefx = EffectMode.Active(vefx.rack)) else this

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
     * FX 側（VEFX の8本 / Filter / 効果量）だけを既定値へ。**EQ の設定は保持する。**
     *
     * 保持するのに [EffectMode.Bypass] へ落とさないのが要点。
     * 素通しは EQ と Filter もバイパスする定義なので、EQ が効いている状態で落とすと
     * **「EQ は残す」と言いながら EQ が黙る**。
     * フラットでなければ**8つとも 0 の `Active`**（＝ EQ ONLY）にする。
     */
    fun onResetFx() {
        applyLive { current ->
            val equalizer = current.settings.equalizer
            current.copy(
                settings = EffectSettings.Default.copy(
                    vefx = if (equalizer.isFlat) {
                        EffectMode.Bypass()
                    } else {
                        EffectMode.Active(VefxRack.Silent)
                    },
                    equalizer = equalizer,
                ),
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
