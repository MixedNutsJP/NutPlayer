package com.mixednuts.nutplayer.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mixednuts.nutplayer.desktop.ui.root.RootScreen
import com.mixednuts.nutplayer.desktop.ui.theme.NutPlayerTheme

/**
 * Windows 版の入口（docs/adr/0033）。
 *
 * **ライブラリも再生も実サーバから**（docs/adr/0042）。
 * 接続先とログインは初回に画面で聞き、`%LOCALAPPDATA%` の下に保存する。
 */
fun main() = application {
    // ウィンドウが閉じるとこのスコープも畳まれる。presenter の購読はこれに紐づく。
    val scope = rememberCoroutineScope()
    val component = remember(scope) { AppComponent(scope) }

    // **再生スレッドを畳んでからプロセスを終える。** デバイスを掴んだままにしない。
    /*
     * **アプリを終わらせる手を渡す**（docs/adr/0054）。
     * Windows は実行中の自分自身を置き換えられないので、
     * インストーラを起こしたらこちらは退く。
     */
    val updatePresenter = remember(component) { component.updatePresenter(quit = ::exitApplication) }

    DisposableEffect(component) {
        onDispose { component.close() }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "NutPlayer",
        /*
         * 窓とタスクバーのアイコン（docs/adr/0053 の追記）。
         *
         * **exe に埋めたアイコンとは別物。** あちらは Windows のシェルが読むもので、
         * 窓のアイコンは AWT の窓へ渡す必要がある。渡さないと Compose の既定が出る。
         *
         * 絵は `installer/IconFromAndroid.java` が .ico と一緒に出す。
         * **同じ絵を2度描かない。**
         */
        icon = painterResource("icon.png"),
        state = rememberWindowState(width = 1280.dp, height = 760.dp),
    ) {
        NutPlayerTheme {
            RootScreen(component, updatePresenter)
        }
    }
}
