package com.mixednuts.nutplayer.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import com.mixednuts.nutplayer.desktop.data.DesktopStorage
import com.mixednuts.nutplayer.desktop.data.WindowSizeSettings
import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.log.LogFiles
import com.mixednuts.nutplayer.desktop.log.LogHeader
import com.mixednuts.nutplayer.desktop.log.Milestone
import com.mixednuts.nutplayer.desktop.update.InstalledVersion
import com.mixednuts.nutplayer.desktop.ui.root.RootScreen
import com.mixednuts.nutplayer.desktop.ui.theme.NutPlayerTheme
import com.mixednuts.nutplayer.desktop.openfile.SingleInstance
import java.awt.GraphicsEnvironment
import java.nio.file.Path

/**
 * Windows 版の入口（docs/adr/0033）。
 *
 * **ライブラリも再生も実サーバから**（docs/adr/0042）。
 * 接続先とログインは初回に画面で聞き、`%LOCALAPPDATA%` の下に保存する。
 *
 * ## 引数で音源を受ける（docs/adr/0079 決定6・7）
 *
 * 関連付けから起動されると、エクスプローラが**ファイルのパスを引数で渡す。**
 *
 * **2つ目のプロセスを立てない。** ロックが取れなければ、
 * パスを1つ目へ渡して自分は終わる。立てると
 * **排他モードで音声デバイスを開けない**（1つ目が占有している）。
 */
fun main(args: Array<String>) {
    val requested = args.firstOrNull()?.takeIf { it.isNotBlank() }

    /*
     * **1つ目かを先に決める。** 窓を作る前に判断しないと、
     * 一瞬だけ2つ目の窓が出てから消えることになる。
     */
    if (!SingleInstance.claim()) {
        requested?.let(SingleInstance::requestOpen)
        return
    }

    /*
     * **記録はここから。** ロックを取れた側だけが書く（docs/adr/0082 決定3）。
     * 譲って終わるプロセスまで書くと、**5世代のうち中身の無い1本を占める。**
     *
     * **組はまだ決めない。** 設定ファイルを開くのは `AppComponent` なので、
     * ここから先の行は決まるまで溜まる（決定2）。
     */
    Log.start(
        directory = DesktopStorage.directory.resolve(LogFiles.DIRECTORY),
        header = LogHeader.ofThisMachine(InstalledVersion.current?.name ?: "不明"),
    )
    Log.milestone(Milestone.STARTUP, "起動しました。")
    requested?.let { Log.debug("OPEN [外から開かれた: $it]") }

    launchWindow(requested)
}

private fun launchWindow(requested: String?) = application {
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
     * 起動中に外から開かれたもの（docs/adr/0079 決定7）。
     *
     * 2つ目のプロセスが置いていったパスを見張る。
     * **ソケットを開かない**（ファイアウォールの許可を求めることになる）。
     *
     * 間隔は 500ms。**長いと「開いたのに鳴らない」**と見え、
     * 短くしても得が無い（人がダブルクリックする速さが上限）。
     */
    LaunchedEffect(component) {
        while (true) {
            delay(WATCH_INTERVAL_MS)
            SingleInstance.consumeRequest()?.let {
                component.rootPresenter.playOpenedFile(Path.of(it))
            }
        }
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
        /*
         * 起動の引数で渡された音源（docs/adr/0079 決定6・docs/adr/0084 決定1）。
         *
         * **窓の1枚目を描き終えてから鳴らす。** ここが `application { }` の直下に
         * あった頃は `Window` と同じ composition で走り、描画を待っていなかったので
         * **「起動しています…」のまま音が出ていた**（ADR-0084 背景）。
         *
         * **`withFrameNanos` は2回待つ。** コールバックは**そのフレームを描く前**に
         * 呼ばれるので、1回で抜けても1枚目はまだ出ていない。2回目で出た後になる。
         *
         * **固定時間では待たない**（決定2）。速い機械では理由なく遅れ、
         * 遅い機械では足りない。**描き終わったという事実そのものを待つ。**
         *
         * **1回だけ。** `component` が作り直されない限り再実行されない。
         */
        LaunchedEffect(component) {
            val path = requested ?: return@LaunchedEffect
            repeat(FRAMES_BEFORE_SOUND) { withFrameNanos { } }
            component.rootPresenter.playOpenedFile(Path.of(path))
        }

        NutPlayerTheme {
            RootScreen(component, updatePresenter)
        }
    }
}

/** 2つ目のプロセスが置いていったパスを見張る間隔（docs/adr/0079 決定7）。 */
private const val WATCH_INTERVAL_MS = 500L

/**
 * 外から開かれた音源を鳴らす前に待つフレーム数（docs/adr/0084 決定1）。
 *
 * **2。** `withFrameNanos` のコールバックは**そのフレームの合成・配置・描画より前**に
 * 呼ばれるので、1 では「1枚目をこれから描くところ」でしかない。
 */
private const val FRAMES_BEFORE_SOUND = 2
