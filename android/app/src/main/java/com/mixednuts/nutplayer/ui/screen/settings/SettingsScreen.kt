package com.mixednuts.nutplayer.ui.screen.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
    onAudioEffectClick: () -> Unit,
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
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        val current = state
        if (current == null) {
            LoadingIndicator(Modifier.padding(inner))
            return@Scaffold
        }

        // 低い画面では中身が縦に収まらない。**Flip6 のカバー画面では
        // 末尾の「ログアウト」が物理的に押せなかった**（docs/adr/0020）。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState()),
        ) {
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

            ListItem(
                modifier = Modifier.clickable { onAudioEffectClick() },
                headlineContent = { Text("オーディオ効果") },
                supportingContent = { Text(current.effectSummary) },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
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
