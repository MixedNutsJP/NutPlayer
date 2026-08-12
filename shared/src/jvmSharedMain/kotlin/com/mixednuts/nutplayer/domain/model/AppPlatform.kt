package com.mixednuts.nutplayer.domain.model

/**
 * 配布物の種類（docs/04-api-design.md §7、docs/adr/0054）。
 *
 * **Android と Windows は別物として配る。** 版も配布経路も独立していて
 * （docs/adr/0036 決定4）、片方を上げてももう片方は上がらない。
 * サーバは同じ入口で両方を扱うので、どちらが欲しいかを名乗る必要がある。
 *
 * [wire] はそのまま `?platform=` に載る。**サーバとの取り決めなので勝手に変えない。**
 */
enum class AppPlatform(val wire: String) {

    ANDROID("android"),

    WINDOWS("windows"),
}
