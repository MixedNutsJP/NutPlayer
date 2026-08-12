package com.mixednuts.nutplayer.desktop.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 設定（docs/adr/0046）。
 *
 * **別ウィンドウにも別画面にもしない。** ライブラリと同じ枠の中で右側だけ差し替える。
 * 再生バーは敷いたままなので、**設定を見ている間も音は止まらず操作もできる。**
 */
@Composable
fun SettingsPane(presenter: SettingsPresenter, modifier: Modifier = Modifier) {
    val state by presenter.uiState.collectAsState()

    // 開くたびに数え直す。閉じている間に増えているのが普通。
    LaunchedEffect(Unit) { presenter.refresh() }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "設定",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(20.dp))
        SectionTitle("接続先")
        Text(
            text = state.serverBaseUrl.ifBlank { "未設定" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Hint("変えるにはログインし直します。")

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Spacer(Modifier.height(24.dp))

        SectionTitle("音声キャッシュ上限")
        Hint("一度受け取った音源を貯めておく量の上限です。超えると、最後に聴いてから古い順に消えます。")
        Spacer(Modifier.height(12.dp))
        Usage(state)

        Spacer(Modifier.height(12.dp))
        CACHE_LIMIT_CHOICES.forEach { bytes ->
            ChoiceRow(
                bytes = bytes,
                isSelected = bytes == state.cacheLimitBytes,
                onSelect = { presenter.selectCacheLimit(bytes) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Hint("下げるとその場で整理します。いま鳴っている曲と、先に読み込んだ次の曲は消しません。")
    }
}

@Composable
private fun Usage(state: SettingsUiState) {
    val used = state.cacheUsedBytes
    val limit = state.cacheLimitBytes.coerceAtLeast(1L)

    Text(
        text = if (state.isMeasuring) {
            "数えています…"
        } else {
            "いま ${formatBytes(used)} / 上限 ${formatBytes(state.cacheLimitBytes)}"
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(0.6f),
    )
}

@Composable
private fun ChoiceRow(bytes: Long, isSelected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.6f)
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = isSelected, onClick = onSelect)
        Text(
            text = if (isDefaultCacheLimit(bytes)) "${bytes / GIB} GB（初期値）" else "${bytes / GIB} GB",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** GB か MB か。**桁を読み違えさせない**ことだけを狙う。 */
internal fun formatBytes(bytes: Long): String =
    if (bytes >= GIB) "%.1f GB".format(bytes.toDouble() / GIB) else "${bytes / (1024 * 1024)} MB"
