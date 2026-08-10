package com.mixednuts.nutplayer.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.ui.component.toMessage

/**
 * アプリ更新の進行と結果（docs/adr/0031）。
 *
 * 状態ごとに出し分けるだけで、判断は [AppUpdateViewModel] に置く。
 */
@Composable
fun AppUpdateDialog(
    status: UpdateStatus,
    onDownload: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (status) {
        UpdateStatus.Idle -> Unit

        UpdateStatus.Checking -> Simple(
            title = "確認しています",
            body = "最新版を問い合わせています…",
            onDismiss = onDismiss,
        )

        UpdateStatus.UpToDate -> Simple(
            title = "最新版です",
            body = "更新はありません。",
            onDismiss = onDismiss,
        )

        is UpdateStatus.Available -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("${status.release.versionName} が利用できます") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    status.release.notes?.let { Text(it) }
                    status.release.sizeBytes?.let {
                        Text(
                            text = "約 ${it / 1024 / 1024} MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDownload) { Text("更新する") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("あとで") } },
        )

        is UpdateStatus.Downloading -> AlertDialog(
            // **閉じられない。** 途中で消すと落とし直しになる。
            onDismissRequest = {},
            title = { Text("ダウンロードしています") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(status.release.versionName)
                    // 長さ不明のときは不定形にする。0% のまま止まって見せない。
                    if (status.progress < 0f) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { status.progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {},
        )

        is UpdateStatus.NeedsPermission -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("インストールの許可が必要です") },
            text = {
                Text(
                    "この端末では、NutPlayer からのインストールを一度だけ許可する必要があります。" +
                        "設定画面が開いたら NutPlayer を許可し、戻ってきてください。",
                )
            },
            confirmButton = {
                TextButton(onClick = onOpenPermissionSettings) { Text("設定を開く") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
        )

        is UpdateStatus.ReadyToInstall -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("インストールできます") },
            text = { Text("${status.release.versionName} をインストールします。") },
            confirmButton = { TextButton(onClick = onInstall) { Text("インストール") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("あとで") } },
        )

        is UpdateStatus.Failed -> Simple(
            title = "更新を確認できませんでした",
            body = status.error.toMessage(),
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun Simple(title: String, body: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}
