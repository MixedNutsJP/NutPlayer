package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.Vefx

/**
 * VEFX の一覧を UI に出すための列挙。**domain には置かない。**
 *
 * `Vefx` は「選ばれている1つ」を表す sealed interface なので、
 * 選択肢を並べるには別に列挙が要る。表示名は UI の関心事なのでここに持つ。
 *
 * 並びは IIDX のペア配置に倣う（docs/07-audio-dsp.md §7）。
 */
enum class VefxKind(val label: String, val hasDepth: Boolean) {
    CHORUS("CHORUS", hasDepth = true),
    FLANGER("FLANGER", hasDepth = true),
    DISTORTION("DISTORTION", hasDepth = true),
    COMPRESSOR("COMPRESSOR", hasDepth = true),
    GARGLE("GARGLE", hasDepth = true),
    EQ_ONLY("EQ ONLY", hasDepth = false),
    OFF("OFF", hasDepth = false),
}

/** `when` を使うので、種別を足すとここがコンパイルエラーになる。 */
fun Vefx.toKind(): VefxKind = when (this) {
    Vefx.Off -> VefxKind.OFF
    Vefx.EqOnly -> VefxKind.EQ_ONLY
    is Vefx.Chorus -> VefxKind.CHORUS
    is Vefx.Flanger -> VefxKind.FLANGER
    is Vefx.Distortion -> VefxKind.DISTORTION
    is Vefx.Compressor -> VefxKind.COMPRESSOR
    is Vefx.Gargle -> VefxKind.GARGLE
}

fun VefxKind.toVefx(depth: EffectAmount): Vefx = when (this) {
    VefxKind.OFF -> Vefx.Off
    VefxKind.EQ_ONLY -> Vefx.EqOnly
    VefxKind.CHORUS -> Vefx.Chorus(depth)
    VefxKind.FLANGER -> Vefx.Flanger(depth)
    VefxKind.DISTORTION -> Vefx.Distortion(depth)
    VefxKind.COMPRESSOR -> Vefx.Compressor(depth)
    VefxKind.GARGLE -> Vefx.Gargle(depth)
}
