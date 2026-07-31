package com.mixednuts.nutplayer

import android.Manifest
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
import com.mixednuts.nutplayer.ui.navigation.NutPlayerNavHost
import com.mixednuts.nutplayer.ui.theme.NutPlayerTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NutPlayerTheme {
                RequestNotificationPermission()
                NutPlayerNavHost(navController = rememberNavController())
            }
        }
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
