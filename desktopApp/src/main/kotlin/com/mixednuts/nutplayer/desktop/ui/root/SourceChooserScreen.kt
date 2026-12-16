package com.mixednuts.nutplayer.desktop.ui.root

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.data.DirectoryChooser
import com.mixednuts.nutplayer.domain.library.LibrarySource

/**
 * 出所を選ぶ（docs/adr/0070 決定5）。
 *
 * **語は「オンライン」「オフライン」の2つ。** スラッシュで繋がない。
 *
 * 初回と、オフラインの置き場が無くなったときに出る。
 * **既定でどちらかに寄せない。** 寄せると、オフラインで使いたい人に
 * ログイン画面を見せることになる。
 */
@Composable
fun SourceChooserScreen(
    error: String?,
    savedOfflineRoot: String,
    onChoose: (LibrarySource) -> Unit,
) {
    // 開いている間だけ持てばよい値なので Composable に閉じる（docs/06 §1.2）。
    var offlineRoot by remember { mutableStateOf(savedOfflineRoot) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center).width(560.dp).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "何を聴きますか",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Choice(
                    title = "オンライン",
                    description = "サーバのライブラリに繋ぎます。ログインが要ります。",
                    onClick = { onChoose(LibrarySource.Online) },
                )

                Choice(
                    title = "オフライン",
                    description = if (offlineRoot.isBlank()) {
                        "手元のフォルダの音源を聴きます。置き場を選んでください。"
                    } else {
                        "手元のフォルダの音源を聴きます。\n$offlineRoot"
                    },
                    // **置き場が無いうちは押せない。** 押しても進めないものを押させない。
                    enabled = offlineRoot.isNotBlank(),
                    onClick = { onChoose(LibrarySource.Offline(offlineRoot)) },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextAction(
                        label = if (offlineRoot.isBlank()) "音源の置き場を選ぶ…" else "置き場を変える…",
                        onClick = {
                            DirectoryChooser.choose("音源の置き場を選ぶ", offlineRoot)
                                ?.let { offlineRoot = it }
                        },
                    )
                }

                Text(
                    // **画面の文言に `**` を書かない。** Compose の Text は Markdown を解釈しない。
                    text = "あとから設定で切り替えられます。" +
                        "オンラインとオフラインは混ざりません（プレイリストも別々です）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Choice(
    title: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.4f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha),
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
        )
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}
