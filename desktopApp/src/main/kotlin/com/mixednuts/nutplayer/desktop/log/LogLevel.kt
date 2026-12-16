package com.mixednuts.nutplayer.desktop.log

/**
 * 記録の段（docs/adr/0082 決定1）。
 *
 * **4段で止める。** `TRACE` は持たない。
 * `DEBUG` との線が引けず、[LogDetail] の数え上げが曖昧になる。
 *
 * **段の名前は必ず行に書く**（決定1）。見本にした記録は段の欄を省く行を持つが、
 * 省くと欄の有無が意味を持ってしまい、`ERROR` を機械的に拾えなくなる。
 */
enum class LogLevel {

    /** 失敗した。利用者に見える不具合。**標準でも必ず出す。** */
    ERROR,

    /** 失敗ではないが、想定と違う。**標準でも必ず出す。** */
    WARN,

    /** 何が起きたかの記録。**[Milestone] が付くものだけ標準で出す。** */
    INFO,

    /** 追いかけるための細かい記録。**調査用でしか出ない。** */
    DEBUG,
    ;

    /** 行に書くときの欄。**左詰めで [COLUMN_WIDTH] 桁**に揃える（決定2）。 */
    val column: String get() = name.padEnd(COLUMN_WIDTH)

    companion object {

        /**
         * 段の欄の幅。見本（RoboOperator）に合わせてある。
         *
         * `DEBUG` の後ろに空白3つが入る幅。**本文の開始位置を揃えるためのもの**で、
         * 広げると既存の記録と並べたときに読みにくくなる。
         */
        const val COLUMN_WIDTH = 8
    }
}
