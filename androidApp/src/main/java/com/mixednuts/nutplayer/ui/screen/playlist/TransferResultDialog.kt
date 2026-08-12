package com.mixednuts.nutplayer.ui.screen.playlist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.playlist.ImportReport

/**
 * インポート／エクスポートの結果。
 *
 * **未解決を黙って捨てない**（docs/08-playlist-and-m3u.md §6）。
 * 別プロジェクトで、照合の取りこぼしに気づかず「欠落」と誤判定したことがある。
 * 曲名まで出せば人間が判断できる。
 */
@Composable
fun TransferResultDialog(state: TransferState, onDismiss: () -> Unit) {
    when (state) {
        TransferState.Idle, TransferState.Working -> Unit
        is TransferState.Imported -> ImportedDialog(state.report, onDismiss)
        is TransferState.Exported -> SimpleDialog(
            title = "書き出しました",
            body = "「${state.playlistName}」を M3U に書き出しました。",
            onDismiss = onDismiss,
        )
        is TransferState.Failed -> SimpleDialog(
            title = "失敗しました",
            body = state.error.toString(),
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ImportedDialog(report: ImportReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("「${report.playlistName}」を取り込みました") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("${report.totalCount} 行中 ${report.addedCount} 曲を追加しました")

                if (report.missingCount > 0) {
                    Text(
                        text = "${report.missingCount} 曲が見つかりませんでした",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    // 高さの上限は掛けない。外側の Column に verticalScroll があり、
                    // AlertDialog 自身も画面に収まる高さへ制限する。
                    // ここで上限を掛けると、**スクロールできないまま末尾が切れる**
                    // （Flip6 のカバー画面は 339dp しかなく、260dp では収まらない）。
                    Column {
                        report.unresolved.take(MISSING_LIST_LIMIT).forEach { entry ->
                            Text(
                                text = "・${entry.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        // 全部並べるとダイアログが画面を覆うので、件数で示す。
                        if (report.missingCount > MISSING_LIST_LIMIT) {
                            Text(
                                text = "ほか ${report.missingCount - MISSING_LIST_LIMIT} 曲",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun SimpleDialog(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

private const val MISSING_LIST_LIMIT = 20
