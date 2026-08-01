package com.mixednuts.nutplayer

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.rememberNavController
import com.mixednuts.nutplayer.deeplink.HandoffCodeReceiver
import com.mixednuts.nutplayer.deeplink.HandoffLinkParser
import com.mixednuts.nutplayer.ui.navigation.NutPlayerNavHost
import com.mixednuts.nutplayer.ui.theme.NutPlayerTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    // Hilt のフィールド注入は lateinit var が不可避。docs/06 §1.2 の明示的な例外。
    @Inject lateinit var handoffCodeReceiver: HandoffCodeReceiver

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeHandoffLink(intent)
        enableEdgeToEdge()
        setContent {
            NutPlayerTheme {
                RequestNotificationPermission()
                NutPlayerNavHost(navController = rememberNavController())
            }
        }
    }

    /** `singleTask` のため、起動済みで受けたリンクはこちらへ届く。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 以後 getIntent() が新しい方を返すようにする。
        setIntent(intent)
        consumeHandoffLink(intent)
    }

    /**
     * 招待リンクのコードを取り出して渡す（docs/adr/0021）。
     *
     * **取り出したら Intent から消す。** `getIntent()` は Activity が再生成されても
     * 元の VIEW Intent を返し続けるため、消さないと開き直すたびに再送してしまう。
     * 本アプリは折りたたみ端末を主対象にしており、`configChanges` を宣言していない
     * （docs/adr/0020）ので、**折りたたむたびに再生成される**。
     *
     * コードも URI もログに出さない。
     */
    private fun consumeHandoffLink(intent: Intent) {
        val code = HandoffLinkParser.codeFrom(intent.dataString) ?: return
        intent.data = null
        handoffCodeReceiver.offer(code)
    }
}

/**
 * 再生通知に必要な権限を要求する。
 *
 * API 33 以降は POST_NOTIFICATIONS が実行時権限になっており、
 * 拒否されると MediaSession の通知が出ない（再生自体は動く）。
 */
@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    NotificationPermissionEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun NotificationPermissionEffect() {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 拒否されても再生は継続する。通知が出ないだけ。 */ }

    LaunchedEffect(Unit) {
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
