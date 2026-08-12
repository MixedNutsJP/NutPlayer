package com.mixednuts.nutplayer.ui.screen.root

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.ui.component.toMessage

/**
 * 招待リンクからの引き継ぎの進行と結果（docs/adr/0021）。
 *
 * `NavHost` と同じ階層に置く。**リンクはどの画面を開いていても届く**ため、
 * `composable {}` の中に置くとその画面にいるときしか出ない。
 */
@Composable
fun HandoffDialog(
    status: HandoffStatus,
    onDismiss: () -> Unit,
    onConfirmServer: () -> Unit,
    onRejectServer: () -> Unit,
) {
    when (status) {
        // 成功したときは遷移そのものが結果の表示になる。ダイアログは出さない。
        HandoffStatus.Idle, HandoffStatus.Succeeded -> Unit
        is HandoffStatus.ConfirmingServer ->
            ConfirmServerDialog(status.host, onConfirmServer, onRejectServer)
        HandoffStatus.Exchanging -> ExchangingDialog()
        is HandoffStatus.Failed -> FailedDialog(status.error, onDismiss)
    }
}

/**
 * 接続先の確認（docs/adr/0028）。
 *
 * **ホスト名だけを出す。** 完全な URL を出すと、長さと符号化で読み飛ばされる。
 * 見分けたいのは「どこへ繋がるか」であって、経路の詳細ではない。
 */
@Composable
private fun ConfirmServerDialog(
    host: String,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
) {
    AlertDialog(
        // 外側をタップして消えると「やめた」のか「見落とした」のか分からない。
        // どちらかを選んでもらう。
        onDismissRequest = onReject,
        title = { Text("接続先の確認") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("この招待リンクは、次のサーバへ接続します。")
                Text(host, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "心当たりがない場合は接続しないでください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("接続する") } },
        dismissButton = { TextButton(onClick = onReject) { Text("やめる") } },
    )
}

/**
 * 交換中。**閉じられない。**
 * コードは1回限りで、途中でやめても復帰手段が無い（招待ページを開き直すしかない）。
 */
@Composable
private fun ExchangingDialog() {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("ログインしています") },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text("招待リンクを確認しています…")
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun FailedDialog(error: AppError, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ログインできませんでした") },
        text = { Text(error.toHandoffMessage()) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/**
 * 401 のときだけ文言を差し替える。
 *
 * 共通の [toMessage] は 401 を「ユーザー名またはパスワードが違います」と訳すが、
 * 引き継ぎではどちらも入力していないので意味を成さない。
 *
 * **`AppError` に専用の値は足していない**（docs/adr/0021 決定3）。
 * `Unauthorized` はもともと呼び出し側で意味が変わる型で、
 * どの資格情報を提示したかを知っているのは `ErrorMapper` ではなくこちら側である。
 */
@Composable
private fun AppError.toHandoffMessage(): String = when (this) {
    AppError.Unauthorized ->
        "リンクの有効期限が切れています。招待ページをもう一度開いてください。"
    else -> toMessage()
}
