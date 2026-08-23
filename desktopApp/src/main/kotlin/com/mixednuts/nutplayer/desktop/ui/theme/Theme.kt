package com.mixednuts.nutplayer.desktop.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * デスクトップ版の配色。
 *
 * Android 版（`androidApp/ui/theme`）は Material You の動的配色を使うが、
 * **Windows には壁紙から色を取る仕組みが無い**ので固定の暗色にする。
 * 音楽を流したまま長時間開いておくアプリなので、明色より暗色を既定にする。
 */
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9CCC65),
    onPrimary = Color(0xFF1B2412),
    surface = Color(0xFF15171A),
    onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xFF23262B),
    onSurfaceVariant = Color(0xFFB4B8BF),
    background = Color(0xFF101216),
    onBackground = Color(0xFFE3E3E3),
    /*
     * HR バッジの地色。**既定のままにしない。**
     * `darkColorScheme()` の `tertiaryContainer` は紫系で、この配色の中で
     * そこだけ別のアプリのように浮く。primary の緑に寄せた暗色を置く。
     */
    tertiaryContainer = Color(0xFF2C3A22),
    onTertiaryContainer = Color(0xFFCDE7A8),
)

@Composable
fun NutPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, content = content)
}
