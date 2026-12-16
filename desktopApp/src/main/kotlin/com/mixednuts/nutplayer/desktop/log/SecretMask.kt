package com.mixednuts.nutplayer.desktop.log

/**
 * 記録に出してはいけない値を伏せる（docs/adr/0082 決定6）。
 *
 * **書く直前の1箇所で掛ける。** 呼ぶ側に気をつけさせない。
 * 気をつける方式は、気をつけ忘れた1箇所で破れる。
 *
 * ## 値ではなく**形**で伏せる
 *
 * 「この文字列を隠す」という持ち方をしない。
 * サーバのユーザ名が `tukas` なら、**`C:\Users\tukas\…` というパスまで壊れる**。
 * パスはそのまま出す方針（決定6）なので、**欄の名前**で引っ掛ける。
 *
 * つまり、伏せたい値は `user=…` や `token: …` の形で書くこと。
 * **裸で書いた値は伏せられない。**
 *
 * ## 伏せ方
 *
 * 見本（RoboOperator）に倣い、**消さずに `*****` で跡を残す**。
 * 消すと「元から無かった」のか「伏せた」のかが分からなくなる。
 *
 * ユーザ名だけは [initials] で**頭と尻を残す**。
 * どのアカウントの話かは分かる必要がある（端末を使い分けるため）。
 */
class SecretMask {

    /** 1行を伏せた形にする。 */
    fun apply(text: String): String =
        text
            .replace(AUTHORIZATION) { "${it.groupValues[1]}$HIDDEN" }
            .replace(SECRET_FIELD) { "${it.groupValues[1]}$HIDDEN" }
            .replace(SECRET_QUERY) { "${it.groupValues[1]}$HIDDEN" }
            .replace(USER_FIELD) { "${it.groupValues[1]}${initials(it.groupValues[2])}" }

    /**
     * ユーザ名を頭と尻だけにする。
     *
     * **2文字以下は全部伏せる。** 頭と尻を残すと元の文字列そのものになる。
     */
    fun initials(name: String): String =
        if (name.length <= SHORTEST_KEPT) HIDDEN else "${name.first()}***${name.last()}"

    private companion object {

        const val HIDDEN = "*****"

        /** 頭と尻を残して意味がある最短の長さ。 */
        const val SHORTEST_KEPT = 2

        /** `Authorization: Bearer xxx` / `authorization=xxx`。**丸ごと伏せる。** */
        val AUTHORIZATION = Regex(
            """(?i)(authorization\s*[:=]\s*)(?:bearer\s+)?\S+""",
        )

        /**
         * 鍵と合言葉の欄。**頭を残さない**（短い鍵は頭だけで推測の足しになる）。
         *
         * 値の終わりは引用符・カンマ・空白・閉じ括弧・`&` のいずれか。
         */
        val SECRET_FIELD = Regex(
            """(?i)("?(?:access_?token|refresh_?token|id_?token|token|password|passwd|pwd|secret|handoff_?code)"?\s*[:=]\s*"?)[^"',&\s}\]]+""",
        )

        /** 問い合わせ文字列に載った鍵。見本と同じく `?*****` の形で残す。 */
        val SECRET_QUERY = Regex(
            """(?i)([?&](?:access_?token|refresh_?token|token|password|code)=)[^&\s]+""",
        )

        /**
         * サーバの資格情報のユーザ名（決定6）。
         *
         * **`Users\` には当たらない。** 欄の名前の直後に `=` か `:` が要る。
         */
        val USER_FIELD = Regex(
            """(?i)(\buser(?:name)?\s*[:=]\s*)([^\s,;&"'}\]]+)""",
        )
    }
}
