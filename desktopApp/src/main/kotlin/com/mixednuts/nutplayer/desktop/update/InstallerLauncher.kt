package com.mixednuts.nutplayer.desktop.update

import java.nio.file.Path

/**
 * インストーラを起こして**自分は退く**（docs/adr/0054 決定4）。
 *
 * **Windows は実行中の自分自身を置き換えられない。**
 * Android は OS のインストーラへ渡せば済むが、こちらは
 * 「別のプロセスに置き換えを任せ、自分は終わる」しかない。
 *
 * 順番が要点。**先に起こしてから終わる**のではなく、
 * **起こしてすぐ終わる**。インストーラ側は `CloseApplications=yes` を持っているが、
 * こちらから退いたほうが確実で、閉じる猶予を待たせずに済む。
 */
class InstallerLauncher(private val quit: () -> Unit) {

    /**
     * [installer] を静かに走らせ、終わったらアプリを開き直させる。
     *
     * 起こせなければ false。**そのときアプリは終わらせない**
     * （終わらせてしまうと、更新もできず画面も消えることになる）。
     */
    fun install(installer: Path): Boolean {
        val started = runCatching {
            ProcessBuilder(
                installer.toAbsolutePath().toString(),
                // 画面を出さない。押すものが無いので出しても待たせるだけ。
                "/SILENT",
                "/NORESTART",
                // **開き直させる。** これを渡さないと更新後に無音で終わる（0053 の [Run]）。
                "/relaunch=1",
            ).start()
        }.getOrNull() ?: return false

        /*
         * **待たない。** `waitFor` するとインストーラが
         * こちらの終了を待ち、こちらはインストーラを待つ形になる。
         */
        if (!started.isAlive && started.exitValue() != 0) return false

        quit()
        return true
    }
}
