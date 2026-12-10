package com.mixednuts.nutplayer.ui.screen.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.about.LicenseNotice
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.StreamQualityPreference
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.ui.component.LoadingIndicator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onServerClick: () -> Unit,
    onAudioEffectClick: () -> Unit,
    onUserGuideClick: () -> Unit,
    onLicenseClick: () -> Unit,
    /** 出所を選び直す（docs/adr/0076 決定7）。 */
    onSourceClick: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    updateViewModel: AppUpdateViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val librarySource by viewModel.librarySource.collectAsStateWithLifecycle()
    val loggedOut by viewModel.loggedOut.collectAsStateWithLifecycle()
    var editingCacheLimit by remember { mutableStateOf(false) }

    LaunchedEffect(loggedOut) {
        if (loggedOut) onLoggedOut()
    }

    // 許可画面は設定アプリなので結果が返らない。画面が再開したときに見直す。
    val updateStatus by updateViewModel.state.collectAsStateWithLifecycle()
    val installedVersion by updateViewModel.installedVersionName.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) updateViewModel.onResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AppUpdateDialog(
        status = updateStatus,
        onDownload = {
            (updateStatus as? UpdateStatus.Available)?.let { updateViewModel.download(it.release) }
        },
        onOpenPermissionSettings = {
            context.startActivity(updateViewModel.permissionSettingsIntent())
        },
        onInstall = {
            // 「もう一度試す」からも来るので、両方の状態から取り出す。
            val target = when (val s = updateStatus) {
                is UpdateStatus.ReadyToInstall -> s.release to s.apk
                is UpdateStatus.NotInstalled -> s.release to s.apk
                else -> null
            }
            target?.let { (release, apk) ->
                // 先に状態を移してから開く。戻ってきたときの判定の起点になる。
                updateViewModel.onInstallLaunched(release, apk)
                context.startActivity(updateViewModel.installIntent(apk))
            }
        },
        onDismiss = updateViewModel::dismiss,
    )

    if (editingCacheLimit) {
        state?.let { current ->
            CacheLimitDialog(
                current = current.settings.audioCacheLimitBytes,
                onSelect = {
                    viewModel.onCacheLimitSelected(it)
                    editingCacheLimit = false
                },
                onDismiss = { editingCacheLimit = false },
            )
        }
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
            /*
             * ライブラリの出所（docs/adr/0076 決定7）。
             *
             * **一番上に置く。** ここが何を見ているかで下の項目の意味が変わる
             * （サーバはオンラインのときだけ、音源の置き場はオフラインのときだけ）。
             * Windows 版も同じ並び。
             */
            ListItem(
                modifier = Modifier.clickable { onSourceClick() },
                headlineContent = { Text("ライブラリの出所") },
                supportingContent = {
                    Text(
                        when (val source = librarySource) {
                            null -> "未選択"
                            LibrarySource.Online -> source.label
                            is LibrarySource.Offline ->
                                if (source.isConfigured) {
                                    "${source.label}・フォルダを選択済み"
                                } else {
                                    "${source.label}・フォルダ未選択"
                                }
                        },
                    )
                },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
            )
            HorizontalDivider()

            /*
             * **オフラインではアカウントを出さない**（docs/adr/0076 決定7）。
             * ログインする相手が居ないので、「未ログイン」と出すのは嘘に近い。
             */
            val session = current.session
            if (librarySource is LibrarySource.Online) {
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
            }


            /*
             * **ここから下の3つはオンラインのときだけ出す。**
             *
             * 接続先・音声キャッシュ上限・ストリーム音質は、
             * どれも**サーバから受け取ることが前提**の設定。
             * オフラインでは触っても何も変わらないので、出すと嘘になる。
             */
            if (librarySource is LibrarySource.Online) {
                ListItem(
                    modifier = Modifier.clickable { onServerClick() },
                    headlineContent = { Text("サーバ") },
                    supportingContent = { Text(current.settings.serverBaseUrl) },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                )
                HorizontalDivider()

                ListItem(
                    modifier = Modifier.clickable { editingCacheLimit = true },
                    headlineContent = { Text("音声キャッシュ上限") },
                    supportingContent = {
                        Text("${current.settings.audioCacheLimitBytes / GIB} GB・変更は次回起動から")
                    },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                )
                HorizontalDivider()

                StreamQualitySection(
                    preference = current.settings.streamQuality,
                    onUnmeteredSelected = viewModel::onUnmeteredQualitySelected,
                    onMeteredSelected = viewModel::onMeteredQualitySelected,
                )
                HorizontalDivider()
            }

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
                modifier = Modifier.clickable { updateViewModel.check() },
                headlineContent = { Text("アプリの更新") },
                supportingContent = { Text("現在 $installedVersion") },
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

            // ライセンス（docs/adr/0074 決定8）。
            // **配布物の中で帰属を果たす。** README は入れた人に届かない。
            ListItem(
                modifier = Modifier.clickable { onLicenseClick() },
                headlineContent = { Text(LicenseNotice.HEADING) },
                supportingContent = { Text(LicenseNotice.APP_LICENSE) },
                trailingContent = {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
            )
            HorizontalDivider()

            // **オフラインではログアウトを出さない。** 切る相手が居ない。
            if (librarySource is LibrarySource.Online) {
                TextButton(
                    onClick = viewModel::onLogOut,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    Text("ログアウト", color = MaterialTheme.colorScheme.error)
                }
            }

            AppInfoFooter()
        }
    }
}

/**
 * 音声キャッシュ上限の選択（docs/adr/0030）。
 *
 * **自由入力にしない。** 桁を1つ間違えると端末の空き容量を食い潰す。
 * 選択肢を並べれば、そもそも不正な値を作れない。
 */
@Composable
private fun CacheLimitDialog(
    current: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("音声キャッシュ上限") },
        text = {
            Column {
                Text(
                    text = "一度受け取った範囲を貯めておく量の上限です。" +
                        "超えると古いものから消えます。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                CACHE_LIMIT_CHOICES.forEach { bytes ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(bytes) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = bytes == current, onClick = { onSelect(bytes) })
                        // 印は定数から導く。既定値を変えたときに書き換え漏れが出ない。
                        Text(
                            if (bytes == AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES) {
                                "${bytes / GIB} GB（初期値）"
                            } else {
                                "${bytes / GIB} GB"
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    // SimpleCache は生成時に上限を受け取ったきり変えられない。
                    // 黙って効かないより、効く時点を先に伝える。
                    text = "変更はアプリを開き直したときから効きます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        // 既に初期値なら押せなくする。押しても何も起きないボタンを残さない。
        dismissButton = {
            TextButton(
                onClick = { onSelect(AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES) },
                enabled = current != AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES,
            ) {
                Text("初期値に戻す")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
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
            text = LicenseNotice.COPYRIGHT,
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
        title = "Wi-Fi接続時",
        selected = preference.onUnmetered,
        onSelect = onUnmeteredSelected,
    )
    StreamQualityChips(
        title = "モバイル回線接続時",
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

/**
 * 選ばせる上限。既定の 2GB を含めること（含めないと現在値が選択表示にならない）。
 * FLAC は1曲 30〜160MB なので、1GB でも十数曲ぶんにしかならない。
 */
internal val CACHE_LIMIT_CHOICES: List<Long> =
    listOf(1L * GIB, 2L * GIB, 4L * GIB, 8L * GIB, 16L * GIB)

/** 初版を出した年。以後は「2026-2030」のように範囲で書き足す。 */
