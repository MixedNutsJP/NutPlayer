package com.mixednuts.nutplayer.desktop.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * ハイレゾ表示。**Android 版と同じ見た目・同じ判定**にする
 * （`ui/component/CommonComponents.kt` の `HighResBadge`）。
 *
 * 意味は「**音源が** ハイレゾであること」で、
 * 「いま機器へハイレゾで出ていること」ではない。
 *
 * Windows 版は出力の実際を**別に**出している。再生バーの
 * `48kHz → 192kHz` と BP バッジがそれで、こちらは音源の素性
 * （→ [ADR-0049](../../../../../../../../docs/adr/0049-choose-the-output-device-and-tell-the-truth-about-bit-perfect.md)）。
 * **2つを混ぜないこと。** 混ぜると「HR と出ているのに BP が消灯している」が
 * 矛盾に見えるが、実際には両立する。
 *
 * 判定は `AudioQuality.isHighResolution`（48kHz 超、または 24bit 以上）。
 * `shared` に置いてあるので Android と食い違わない。
 */
@Composable
fun HighResBadge(modifier: Modifier = Modifier) {
    Text(
        text = "HR",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
