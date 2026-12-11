package com.mixednuts.nutplayer.ui.screen.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.about.LicenseNotice
import com.mixednuts.nutplayer.about.LicensedWork

/**
 * ライセンス（docs/adr/0074 決定8）。
 *
 * 状態を持たないので ViewModel を置かない。**表示するだけの画面に
 * 3点セットを機械的に作らない**（docs/06 §2。`UserGuideScreen` と同じ）。
 *
 * **文言は [LicenseNotice] が持つ。** Windows 版と同じものを出すため、
 * この画面には並べ方しか書かない。
 *
 * 同梱の Java 実行環境は**出さない。** あれは Windows の installer にだけ入る。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(LicenseNotice.HEADING) },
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
        // 低い画面（Flip6 カバー）では収まらない。スクロールを前提にする。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                /*
                 * **版は `BuildConfig` から取る。** 情報源は
                 * `build.gradle.kts` の `appVersionName` 一つ（docs/09-release.md §5）。
                 */
                Text(
                    text = "NutPlayer ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${LicenseNotice.COPYRIGHT} — ${LicenseNotice.APP_LICENSE}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )

                /*
                 * **商用の案内を出す**（docs/adr/0077 決定2）。
                 *
                 * 配布物だけ受け取る人は README を読まない。
                 * 「相談してください」だけでは相談できないので宛先まで出す。
                 */
                Text(
                    text = LicenseNotice.COMMERCIAL_USE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    text = LicenseNotice.COMMERCIAL_CONTACT,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            HorizontalDivider()

            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    text = LicenseNotice.LEAD,
                    style = MaterialTheme.typography.bodyMedium,
                )
                LicenseNotice.works.forEach { work ->
                    WorkRow(work)
                }
                Text(
                    text = LicenseNotice.WHERE_TO_READ_ANDROID,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/**
 * 成果物1件。
 *
 * **名前とライセンスを縦に並べる。** 横に並べると長い名前が折り返して
 * ライセンス名と混ざる（Flip6 のカバー画面で読めなくなる）。
 */
@Composable
private fun WorkRow(work: LicensedWork) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(
            text = work.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = work.license,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
