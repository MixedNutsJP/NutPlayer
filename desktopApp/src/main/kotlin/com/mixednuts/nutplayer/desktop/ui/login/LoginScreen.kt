package com.mixednuts.nutplayer.desktop.ui.login

import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import com.mixednuts.nutplayer.desktop.ui.component.rememberSelfRemovingClick
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.result.AppError

/**
 * ログイン画面。接続先の入力も兼ねる。
 *
 * **アプリに会員登録は作らない**（docs/adr/0021）。登録はブラウザで完結し、
 * ここが受け持つのは既存の会員の認証だけ。
 */
@Composable
fun LoginScreen(
    presenter: LoginPresenter,
    initialServerUrl: String,
    restoreError: AppError?,
) {
    val state by presenter.state.collectAsState()

    // 入力途中の値は確定するまで外に意味を持たないので Composable に閉じる（docs/06 §1.2）。
    var server by remember { mutableStateOf(initialServerUrl) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val busy = state is LoginUiState.InProgress
    /*
     * 通ると画面ごと入れ替わる。**焦点はパスワード欄に載ったまま**なので、
     * ここで外しておかないと後で無関係な場所が落ちる（docs/adr/0057）。
     * Enter からもボタンからも同じ道を通す。
     */
    val submit = rememberSelfRemovingClick { presenter.signIn(server, username, password) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center).width(420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "NutPlayer",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "会員制です。登録はブラウザで行ってください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )

                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text("接続先") },
                    placeholder = { Text("https://…") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.width(420.dp),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("ユーザー名") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.width(420.dp),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("パスワード") },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    // Enter で送れるようにする。3つ埋めてボタンへマウスを運ぶ操作が煩わしい。
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.width(420.dp),
                )

                Button(onClick = submit, enabled = !busy, modifier = Modifier.width(420.dp)) {
                    Text(if (busy) "接続しています…" else "ログイン")
                }

                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                }

                Message(state = state, restoreError = restoreError)
            }
        }
    }
}

@Composable
private fun Message(state: LoginUiState, restoreError: AppError?) {
    val message = when {
        state is LoginUiState.Failed -> describe(state.error)
        // 保存済みトークンでの復元に失敗した場合は、その理由を出す。
        // 黙ってログイン画面へ戻すと「なぜまた聞かれるのか」が分からない。
        restoreError != null -> "前回のセッションを復元できませんでした: ${describe(restoreError)}"
        else -> null
    } ?: return

    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

/**
 * 利用者に見せる文言。
 *
 * **ログイン中だけ [AppError.Unauthorized] の意味が違う。**
 * ここでは資格情報の誤りだが、他の場面ではセッション切れを指す。
 * それ以外は [AppErrorText] に任せる（種別が増えたときの漏れはあちらが検出する）。
 */
private fun describe(error: AppError): String =
    if (error == AppError.Unauthorized) {
        "ユーザー名かパスワードが違います"
    } else {
        AppErrorText.of(error)
    }
