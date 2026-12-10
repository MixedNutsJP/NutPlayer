package com.mixednuts.nutplayer.ui.screen.effect

import com.mixednuts.nutplayer.domain.audio.EffectAmount
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.EqualizerSettings
import com.mixednuts.nutplayer.domain.audio.FilterPosition
import com.mixednuts.nutplayer.domain.audio.GainDb
import com.mixednuts.nutplayer.domain.audio.EffectIntensity
import com.mixednuts.nutplayer.domain.audio.EffectMode
import com.mixednuts.nutplayer.domain.audio.VefxRack

/**
 * プリセット。IIDX には無いので本アプリ独自。
 *
 * **プリセット名は保存しない。** 値とプリセット名が食い違う状態を作れてしまうため、
 * 現在値を照合してラベルを引く（docs/adr/0013）。
 */
data class EffectPreset(val label: String, val settings: EffectSettings)

object EffectPresets {

    const val CUSTOM_LABEL: String = "カスタム"

    val all: List<EffectPreset> = listOf(
        preset("フラット", 0f, 0f, 0f, 0f),
        preset("ロック", 3f, -1f, 2f, 3f),
        preset("ポップス", 2f, 0f, 1f, 2f),
        preset("ジャズ", 2f, 0f, 0f, 2f),
        preset("クラシック", 1f, 0f, 0f, 2f),
        preset("ボーカル", -2f, 1f, 3f, 1f),
        preset("低音強調", 6f, 2f, 0f, 0f),
        // 小音量では等ラウドネス曲線により低域と高域が痩せる。
        // 両端を上げつつ軽くコンプを掛けると聴きやすい。自宅再生という用途に合う。
        EffectPreset(
            label = "夜間（小音量）",
            settings = EffectSettings(
                vefx = EffectMode.Active(VefxRack(compressor = EffectAmount.of(0.4f))),
                equalizer = equalizer(4f, 0f, 0f, 3f),
                filter = FilterPosition.Bypass,
                intensity = EffectIntensity.Full,
            ),
        ),
    )

    /** 現在値に一致するプリセット名。無ければ「カスタム」。 */
    fun labelFor(settings: EffectSettings): String =
        all.firstOrNull { it.settings == settings }?.label ?: CUSTOM_LABEL

    private fun preset(label: String, low: Float, lowMid: Float, hiMid: Float, hi: Float) =
        EffectPreset(
            label = label,
            settings = EffectSettings(
                /*
                 * フラット以外は EQ を効かせたいので EQ ONLY にする（素通しだと効かない）。
                 * **EQ ONLY は「8つとも深さ 0 の Active」**（docs/adr/0071 決定5）。
                 */
                vefx = if (label == "フラット") {
                    EffectMode.Bypass()
                } else {
                    EffectMode.Active(VefxRack.Silent)
                },
                equalizer = equalizer(low, lowMid, hiMid, hi),
                filter = FilterPosition.Bypass,
                intensity = EffectIntensity.Full,
            ),
        )

    private fun equalizer(low: Float, lowMid: Float, hiMid: Float, hi: Float) = EqualizerSettings(
        low = GainDb.of(low),
        lowMid = GainDb.of(lowMid),
        hiMid = GainDb.of(hiMid),
        hi = GainDb.of(hi),
    )
}
