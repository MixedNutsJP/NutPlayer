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
     * 1種類の深さを変える（docs/adr/0071 決定2・4）。
     *
     * **他の7つはそのまま。** 8種類は同時に掛かるので、
     * 1本を動かしても他が消えてはいけない。
     *
     * **深さを動かしたら素通しを解く。** 素通しのままつまみだけ動くと、
     * 「動かしているのに音が変わらない」状態になる。
     */
    fun setDepth(kind: VefxKind, depth: Float) {
        val amount = EffectAmount.of(depth)
        update { settings ->
            settings.copy(vefx = EffectMode.Active(kind.applyTo(settings.vefx.rack, amount)))
        }
    }

    /**
     * まるごと素通しにするか（docs/adr/0071 決定5）。
     *
     * **深さは残す。** 戻したときに8本を作り直さずに済む。
     */
    fun setBypass(bypass: Boolean) {
        update { settings ->
            settings.copy(
                // **覚えている位置を持ち越す。** 戻したときに同じ音になる。
                vefx = if (bypass) {
                    EffectMode.Bypass(settings.vefx.rack)
                } else {
                    EffectMode.Active(settings.vefx.rack)
                },
            )
        }
    }

    /** 8つとも 0 にする。**`EQ ONLY` はこれ**（docs/adr/0071 決定5）。 */
    fun clearVefx() {
        update { it.copy(vefx = EffectMode.Active(VefxRack.Silent)) }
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
     * FX 側（VEFX の8本 / Filter / 効果量）だけを既定値へ。**EQ の設定は保持する。**
     *
     * **保持するのに [EffectMode.Bypass] へ落とさないのが要点。**
     * `Bypass` は EQ と Filter もバイパスする定義なので、EQ が効いている状態で
     * 落とすと「EQ は残す」と言いながら EQ が黙る。
     * フラットでなければ**8つとも 0 の `Active`**（＝ EQ ONLY）にする。
     *
     * Android 版（`AudioEffectViewModel.onResetFx`）と同じ判断。
     */
    fun resetFx() {
        val equalizer = effects.value.equalizer
        control.setEffects(
            EffectSettings.Default.copy(
                vefx = if (equalizer.isFlat) EffectMode.Bypass() else EffectMode.Active(VefxRack.Silent),
                equalizer = equalizer,
            ),
        )
    }

    private fun update(transform: (EffectSettings) -> EffectSettings) {
        control.setEffects(transform(effects.value))
    }

}

/**
 * 画面に並べる8種類（docs/adr/0071 決定3・4）。
 *
 * **並びは聞き取ったとおり**で、信号が流れる順ではない。
 * 信号の順は `VefxStage` が決める（非線形 → 変調 → 時間・空間）。
 * **矢印は描かない。** 描くと信号の順に見えて嘘になる。
 */
enum class VefxKind(val label: String) {
    ECHO("ECHO"),
    REVERB("REVERB"),
    COMPRESSOR("COMPRESSOR"),
    REVERB_EX("REVERB EX"),
    CHORUS("CHORUS"),
    FLANGER("FLANGER"),
    GARGLE("GARGLE"),
    DISTORTION("DISTORTION"),
    ;

    fun depthOf(rack: VefxRack): EffectAmount = when (this) {
        ECHO -> rack.echo
        REVERB -> rack.reverb
        COMPRESSOR -> rack.compressor
        REVERB_EX -> rack.reverbEx
        CHORUS -> rack.chorus
        FLANGER -> rack.flanger
        GARGLE -> rack.gargle
        DISTORTION -> rack.distortion
    }

    /**
     * この1つだけ差し替えた束を返す。
     *
     * `when` を網羅させるので、`VefxRack` に深さを足したときに
     * **ここの漏れをコンパイラが指摘する**（docs/07-audio-dsp.md §10）。
     */
    fun applyTo(rack: VefxRack, depth: EffectAmount): VefxRack = when (this) {
        ECHO -> rack.copy(echo = depth)
        REVERB -> rack.copy(reverb = depth)
        COMPRESSOR -> rack.copy(compressor = depth)
        REVERB_EX -> rack.copy(reverbEx = depth)
        CHORUS -> rack.copy(chorus = depth)
        FLANGER -> rack.copy(flanger = depth)
        GARGLE -> rack.copy(gargle = depth)
        DISTORTION -> rack.copy(distortion = depth)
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
