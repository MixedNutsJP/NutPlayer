package com.mixednuts.nutplayer.domain.model

/**
 * 配布物の種類（docs/adr/0075 決定7）。
 *
 * **Android と Windows は別物として配る。** 版も配布経路も独立していて
 * （docs/adr/0036 決定4）、片方を上げてももう片方は上がらない。
 *
 * ## 名乗るのをやめた
 *
 * 以前はサーバへ `?platform=android|windows` と**尋ねていた**。
 * あれは「サーバがこの引数を黙って無視すると、Windows 版が APK を
 * `setup.exe` として実行しに行く」という危うさを抱えていた（docs/adr/0054 決定5）。
 *
 * いまは GitHub Releases の**資産のファイル名で選ぶ**ので
 * （`UpdateSource.assetNameOf`）、**取り違えが構造的に起きない。**
 * `wire` はその取り決めのためにあったので落とした。
 */
enum class AppPlatform {

    ANDROID,

    WINDOWS,
}
