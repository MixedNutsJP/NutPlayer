package com.mixednuts.nutplayer.ui.screen.source

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.library.LibrarySource

/**
 * ライブラリの出所を選ぶ（docs/adr/0076 決定7、docs/adr/0070 決定5）。
 *
 * **既定でどちらにも寄せない。** サーバを持たない人を
 * ログイン画面で詰まらせないため、起動時にここを通す。
 *
 * 語は **「オンライン」「オフライン」** の2つ（スラッシュで繋がない）。
 *
 * ## 権限ダイアログを出さない
 *
 * オフラインは `ACTION_OPEN_DOCUMENT_TREE` でフォルダを選ばせる（決定1）。
 * `READ_MEDIA_AUDIO` も `MANAGE_EXTERNAL_STORAGE` も要求しない。
 * **選んだフォルダ以外は読めない**ので、利用者から見て範囲が明らか。
 *
 * 状態を持たないので ViewModel を置かない。**選んだ結果を外へ渡すだけ**
 * （docs/06 §2。`UserGuideScreen` と同じ）。
 */
@Composable
fun SourceChooserScreen(
    onChoose: (LibrarySource) -> Unit,
    /** 前に選んだフォルダ。空なら未選択。 */
    savedOfflineRoot: String = "",
) {
    /*
     * **`OpenDocumentTree` を使う。** 返るのは tree URI で、
     * `takePersistableUriPermission` を呼ばないと**次回起動で読めなくなる。**
     * 呼ぶのは受け取った側（`RootViewModel`）。
     */
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onChoose(LibrarySource.Offline(uri.toString()))
    }

    Scaffold(
        // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { inner ->
        // 低い画面（Flip6 カバー）では収まらない。スクロールを前提にする。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "どちらで使いますか",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "あとから設定で変えられます。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Choice(
                title = "オフライン",
                body = "端末に入っている音源を鳴らします。サーバは要りません。",
                action = if (savedOfflineRoot.isBlank()) "フォルダを選ぶ" else "フォルダを選び直す",
                onClick = { pickFolder.launch(null) },
                secondary = savedOfflineRoot.isNotBlank(),
                onSecondary = { onChoose(LibrarySource.Offline(savedOfflineRoot)) },
                secondaryLabel = "前に選んだフォルダを使う",
            )

            Choice(
                title = "オンライン",
                body = "自分で建てたサーバに繋ぎます。接続先の入力とログインが要ります。",
                action = "サーバに繋ぐ",
                onClick = { onChoose(LibrarySource.Online) },
            )
        }
    }
}

/** 選択肢1つ。**説明を添える** — 語だけでは何が起きるか分からない。 */
@Composable
private fun Choice(
    title: String,
    body: String,
    action: String,
    onClick: () -> Unit,
    secondary: Boolean = false,
    onSecondary: () -> Unit = {},
    secondaryLabel: String = "",
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (secondary) {
                Button(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) {
                    Text(secondaryLabel)
                }
                OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                    Text(action)
                }
            } else {
                Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                    Text(action)
                }
            }
        }
    }
}
