package com.mixednuts.nutplayer.ui.screen.serversetup

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ServerSetupScreen(
    onConfigured: () -> Unit,
    onUserGuideClick: () -> Unit,
    viewModel: ServerSetupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.status) {
        if (state.status is ServerSetupStatus.Configured) onConfigured()
    }

    // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(24.dp)
                // 低い画面や IME 展開時にボタンが画面外へ出る（docs/adr/0020）。
                .verticalScroll(rememberScrollState())
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Text("NutPlayer", style = MaterialTheme.typography.headlineMedium)
            Text("接続先のサーバを指定してください。", style = MaterialTheme.typography.bodyMedium)

            val invalid = state.status as? ServerSetupStatus.Invalid
            OutlinedTextField(
                value = state.url,
                onValueChange = viewModel::onUrlChange,
                label = { Text("サーバ URL") },
                singleLine = true,
                isError = invalid != null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    capitalization = KeyboardCapitalization.None,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            invalid?.let {
                Text(
                    text = it.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Button(
                onClick = viewModel::submit,
                enabled = state.status !is ServerSetupStatus.Saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.status is ServerSetupStatus.Saving) "保存中…" else "次へ")
            }

            // **最初に出る画面**なので、ここに導線が無いと使い方に辿り着けない
            // （docs/adr/0027）。招待リンクを開く順序もここに書いてある。
            TextButton(onClick = onUserGuideClick, modifier = Modifier.fillMaxWidth()) {
                Text("使い方")
            }
        }
    }
}
