package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.model.AppVersion

/**
 * いま動いている版（docs/adr/0054）。
 *
 * `desktopApp/build.gradle.kts` の `desktopAppVersion` が
 * `-Dnutplayer.version=…` として焼き込まれる。**開発中の起動でも配布物でも同じ値**が入る。
 *
 * `jpackage.app-version` でも取れるが、あれは配布物にしか入らないので、
 * 開発中は分からないまま「更新がある」と出てしまう。
 *
 * **読めなければ null。** その場合は更新の確認をしない（[UpdatePresenter]）。
 * 分からない版を 0.0.0 と決めつけると、**毎回「更新があります」と言い続ける。**
 */
object InstalledVersion {

    private const val PROPERTY = "nutplayer.version"

    val current: AppVersion? by lazy {
        System.getProperty(PROPERTY)
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { AppVersion.of(it) }.getOrNull() }
    }
}
