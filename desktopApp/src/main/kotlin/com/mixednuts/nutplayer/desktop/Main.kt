package com.mixednuts.nutplayer.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.mixednuts.nutplayer.desktop.data.WindowSizeSettings
import com.mixednuts.nutplayer.desktop.ui.root.RootScreen
import com.mixednuts.nutplayer.desktop.ui.theme.NutPlayerTheme
import java.awt.GraphicsEnvironment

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

    /*
     * 前回の大きさで開く（docs/adr/0065 決定2）。
     *
     * キューの面は**窓の中で場所を分ける**ので、狭ければ利用者が窓を広げる。
     * 覚えておかないと、**起動のたびに同じ調整をやり直す**ことになる。
     *
     * 画面へ収まるかはここで見る。**設定ファイルに何が入っていても窓は画面に出る**（決定5）。
     */
    val savedSize = remember(component) {
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        component.savedWindowSize.fittedInto(
            availableWidthDp = screen.width.toFloat(),
            availableHeightDp = screen.height.toFloat(),
        )
    }
    val windowState = rememberWindowState(
        width = savedSize.widthDp.dp,
        height = savedSize.heightDp.dp,
    )

    Window(
        /*
         * **閉じるときに1回だけ覚える**（docs/adr/0065 決定4）。
         * 掴んでいる間ずっと書くと、1回の操作でファイルを何十回も書くことになる。
         *
         * 最大化中は覚えない。`WindowState.size` が持つのは元へ戻したときの大きさで、
         * **画面いっぱいの値ではない**が、最大化したまま終えた人に
         * 次も最大化を期待させる手当ては別の話（→ 宿題）。
         */
        onCloseRequest = {
            if (windowState.placement == WindowPlacement.Floating) {
                component.rememberWindowSize(
                    WindowSizeSettings(
                        widthDp = windowState.size.width.value,
                        heightDp = windowState.size.height.value,
                    ),
                )
            }
            exitApplication()
        },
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
        state = windowState,
    ) {
        NutPlayerTheme {
            RootScreen(component, updatePresenter)
        }
    }
}
