package com.mixednuts.nutplayer.ui.screen.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.ui.component.LoadingIndicator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val loggedOut by viewModel.loggedOut.collectAsStateWithLifecycle()

    LaunchedEffect(loggedOut) {
        if (loggedOut) onLoggedOut()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { inner ->
        val current = state
        if (current == null) {
            LoadingIndicator(Modifier.padding(inner))
            return@Scaffold
        }

        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            val session = current.session
            ListItem(
                headlineContent = { Text("アカウント") },
                supportingContent = {
                    Text(
                        when (session) {
                            is Session.Authenticated -> session.user.displayName
                            Session.Unauthenticated -> "未ログイン"
                        },
                    )
                },
            )
            HorizontalDivider()

            ListItem(
                headlineContent = { Text("サーバ") },
                supportingContent = { Text(current.settings.serverBaseUrl) },
            )
            HorizontalDivider()

            ListItem(
                headlineContent = { Text("音声キャッシュ上限") },
                supportingContent = {
                    Text("${current.settings.audioCacheLimitBytes / GIB} GB")
                },
            )
            HorizontalDivider()

            // 将来のエフェクト実装の置き場（docs/adr/0009）。
            // 設定できるのに効かない状態を避けるため無効表示にしてある。
            ListItem(
                headlineContent = {
                    Text(
                        "オーディオ効果",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                supportingContent = {
                    Text(
                        "準備中（イコライザ・エフェクト）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            HorizontalDivider()

            TextButton(
                onClick = viewModel::onLogOut,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Text("ログアウト", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private const val GIB = 1024L * 1024 * 1024
