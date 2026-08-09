package com.mixednuts.nutplayer.ui.screen.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.StreamQualityPreference
import com.mixednuts.nutplayer.ui.component.LoadingIndicator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAudioEffectClick: () -> Unit,
    onUserGuideClick: () -> Unit,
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

            StreamQualitySection(
                preference = current.settings.streamQuality,
                onUnmeteredSelected = viewModel::onUnmeteredQualitySelected,
                onMeteredSelected = viewModel::onMeteredQualitySelected,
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

            ListItem(
                modifier = Modifier.clickable { onUserGuideClick() },
                headlineContent = { Text("使い方") },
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

            AppInfoFooter()
        }
    }
}

/**
 * 版と著作権表示。
 *
 * **版を併記する。** 不具合の連絡をもらったときに「どの版か」を
 * 利用者に確認できる場所が要る。`BuildConfig` から取るので手で書き換えない
 * （版の情報源は `build.gradle.kts` の `versionName` 一つ。docs/09-release.md §5）。
 */
@Composable
private fun AppInfoFooter() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "NutPlayer ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "© $COPYRIGHT_YEAR MixedNuts",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * ストリーム音質を接続種別ごとに選ばせる（docs/adr/0025）。
 *
 * **手動の切り替えは置かない。** 出先で毎回切り替えるのは現実的でなく、
 * 切り替え忘れがそのまま通信量になる。どちらの回線に何を使うかだけを決めてもらい、
 * 適用は端末の従量判定に任せる。
 */
@Composable
private fun StreamQualitySection(
    preference: StreamQualityPreference,
    onUnmeteredSelected: (StreamQuality) -> Unit,
    onMeteredSelected: (StreamQuality) -> Unit,
) {
    ListItem(
        headlineContent = { Text("ストリーム音質") },
        supportingContent = {
            Text("回線に応じて自動で切り替わる。変更は次に再生を始めたときから効く")
        },
    )
    StreamQualityChips(
        title = "Wi-Fi など（非従量）",
        selected = preference.onUnmetered,
        onSelect = onUnmeteredSelected,
    )
    StreamQualityChips(
        title = "モバイルなど（従量制）",
        selected = preference.onMetered,
        onSelect = onMeteredSelected,
    )
}

@Composable
private fun StreamQualityChips(
    title: String,
    selected: StreamQuality,
    onSelect: (StreamQuality) -> Unit,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    // 3つしかないので LazyRow にはしない。横に並べきる。
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StreamQuality.entries.forEach { quality ->
            FilterChip(
                selected = quality == selected,
                onClick = { onSelect(quality) },
                label = { Text(quality.label) },
            )
        }
    }
    // 選択中のものだけ目安を出す。3つ全部に添えると chip が縦に伸びて読みにくい。
    Text(
        text = selected.dataUsage,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

private const val GIB = 1024L * 1024 * 1024

/** 初版を出した年。以後は「2026-2030」のように範囲で書き足す。 */
private const val COPYRIGHT_YEAR = "2026"
