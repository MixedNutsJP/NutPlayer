package com.mixednuts.nutplayer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Seed = Color(0xFF7C6BF0)

private val DarkColors = darkColorScheme(
    primary = Seed,
    secondary = Color(0xFF9C8FF5),
    background = Color(0xFF121218),
    surface = Color(0xFF1B1B23),
)

private val LightColors = lightColorScheme(
    primary = Seed,
    secondary = Color(0xFF5B4CC4),
)

@Composable
fun NutPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    // Android 12 以降は壁紙由来の配色を使う。音楽アプリはジャケットが主役なので
    // アプリ側の色は端末に馴染ませる。
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
