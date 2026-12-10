package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.VefxRack

/**
 * 画面に並べる8種類（docs/adr/0071 決定3・4）。**domain には置かない。**
 *
 * `VefxRack` は深さの束で、「どの順で並べるか」「何と呼ぶか」は UI の関心事。
 *
 * **並びは聞き取ったとおり**で、信号が流れる順ではない。
 * 信号の順は `VefxStage` が決める（非線形 → 変調 → 時間・空間）。
 * **矢印は描かない。** 描くと信号の順に見えて嘘になる。
 *
 * Windows 版にも同じ列挙がある（`desktop.ui.effect.VefxKind`）。
 * **共有しない。** 画面の都合は platform ごとに違いうる（docs/adr/0037）。
 */
enum class VefxKind(val label: String) {
    ECHO("ECHO"),
    REVERB("REVERB"),
    COMPRESSOR("COMP"),
    REVERB_EX("REV EX"),
    CHORUS("CHORUS"),
    FLANGER("FLANGER"),
    GARGLE("GARGLE"),
    DISTORTION("DIST"),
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
