package com.mixednuts.nutplayer.desktop.ui.effect

import com.mixednuts.nutplayer.desktop.audio.EffectControl
import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.Vefx
import kotlinx.coroutines.flow.StateFlow

/**
 * 効果画面の状態（docs/adr/0051）。
 *
 * **状態を自分で持たない。** 値の持ち主は [EffectControl]（＝再生エンジン）で、
 * ここは畳み方だけを知っている。持つと、鳴っている音と画面が食い違いうる。
 *
 * 画面が持つのは**畳む前の値**。実効値（`resolved()`）を出すと、
 * 効果量を下げた瞬間に全スライダーが動いて見える（`EffectSettings` の但し書き）。
 */
class EffectPresenter(private val control: EffectControl) {

    val effects: StateFlow<EffectSettings> = control.effects

    /** 効果が実際に掛かるか。BP のときは掛からない（docs/adr/0035 決定2）。 */
    val applies: StateFlow<Boolean> = control.effectsApply

    /**
     * VEFX の種別を変える。
     *
     * **深さは持ち越す。** 種別を選び直すたびに深さが既定へ戻ると、
     * 聴き比べのたびにつまみを合わせ直すことになる。
     */
    fun selectVefx(vefx: Vefx) {
        update { it.copy(vefx = vefx) }
    }

    fun setDepth(depth: Float) {
        val current = effects.value.vefx
        if (current !is Vefx.Modulated) return
        selectVefx(withDepth(current, EffectAmount.of(depth)))
    }

    fun setBand(band: EqualizerBand, decibels: Float) {
        val gain = GainDb.of(decibels)
        update { settings ->
            val equalizer = settings.equalizer
            settings.copy(
                equalizer = when (band) {
                    EqualizerBand.LOW -> equalizer.copy(low = gain)
                    EqualizerBand.LOW_MID -> equalizer.copy(lowMid = gain)
                    EqualizerBand.HI_MID -> equalizer.copy(hiMid = gain)
                    EqualizerBand.HI -> equalizer.copy(hi = gain)
                },
            )
        }
    }

    fun setFilter(position: Float) {
        update { it.copy(filter = FilterPosition.of(position)) }
    }

    fun setIntensity(value: Float) {
        update { it.copy(intensity = EffectIntensity.of(value)) }
    }

    /** EQ をフラットへ。**FX 側は残す。** */
    fun resetEqualizer() {
        update { it.copy(equalizer = EqualizerSettings.Flat) }
    }

    /**
     * FX 側（VEFX / 深さ / Filter / 効果量）だけを既定値へ。**EQ の設定は保持する。**
     *
     * **保持するのに [Vefx.Off] へ落とさないのが要点。**
     * `Off` は EQ と Filter もバイパスする定義なので、EQ が効いている状態で `Off` にすると
     * 「EQ は残す」と言いながら EQ が黙る。フラットでなければ [Vefx.EqOnly] に落とす。
     *
     * Android 版（`AudioEffectViewModel.onResetFx`）と同じ判断。
     */
    fun resetFx() {
        val equalizer = effects.value.equalizer
        control.setEffects(
            EffectSettings.Default.copy(
                vefx = if (equalizer.isFlat) Vefx.Off else Vefx.EqOnly,
                equalizer = equalizer,
            ),
        )
    }

    private fun update(transform: (EffectSettings) -> EffectSettings) {
        control.setEffects(transform(effects.value))
    }

    /**
     * 深さだけ差し替える。
     *
     * `when` を網羅させるので、`Vefx` に種別を足したときに
     * **ここの漏れをコンパイラが指摘する**（docs/07-audio-dsp.md §10）。
     */
    private fun withDepth(vefx: Vefx.Modulated, depth: EffectAmount): Vefx = when (vefx) {
        is Vefx.Chorus -> vefx.copy(depth = depth)
        is Vefx.Flanger -> vefx.copy(depth = depth)
        is Vefx.Distortion -> vefx.copy(depth = depth)
        is Vefx.Compressor -> vefx.copy(depth = depth)
        is Vefx.Gargle -> vefx.copy(depth = depth)
    }
}

/**
 * IIDX の4バンド（docs/adr/0013）。
 *
 * 中心周波数は表示のためだけに持つ。**実際の値は DSP 側の設計定数**で、
 * ここに書いてあるのは利用者へ見せる目安（docs/07-audio-dsp.md §4）。
 */
enum class EqualizerBand(val label: String, val hint: String) {
    LOW("LOW", "80Hz"),
    LOW_MID("LOW-MID", "500Hz"),
    HI_MID("HI-MID", "3kHz"),
    HI("HI", "12kHz"),
    ;

    fun decibelsOf(equalizer: EqualizerSettings): Float = when (this) {
        LOW -> equalizer.low.decibels
        LOW_MID -> equalizer.lowMid.decibels
        HI_MID -> equalizer.hiMid.decibels
        HI -> equalizer.hi.decibels
    }
}
