package com.mixednuts.nutplayer.domain.network

/**
 * 利用者が打ち込んだ接続先（→ [ADR-0056](../../../../../../../../docs/adr/0056-sign-out-and-switch-servers-from-the-desktop-settings-pane.md)）。
 *
 * **整え方と受け付けない理由を1か所に持つ。** 入力欄は Android の
 * `ServerSetupScreen` と Windows の設定の面の2つあり、片方だけ規則が変わると
 * **同じ文字列が端末では通ってPCでは弾かれる**ことになる。
 *
 * ここでは**形しか見ない。** 実際に繋がるかどうかはログインで分かる
 * （未認証で叩ける口がサーバに無い）。
 */
@JvmInline
value class ServerUrlInput(private val raw: String) {

    /**
     * 前後の空白と末尾のスラッシュを落とした形。**保存するのはこれ。**
     *
     * 末尾のスラッシュをここで落とすので、URL を組み立てる側で毎回気にしなくてよい。
     *
     * **スキームの `//` は落とさない。** 単に `trimEnd('/')` すると `https://` が
     * `https:` になり、ホスト名を打ち忘れただけの人に
     * 「http:// で始まる URL を入力してください」と返すことになる
     * （Android の `ServerSetupViewModel` にあった挙動。移すときに気づいた）。
     */
    val normalized: String
        get() {
            val trimmed = raw.trim()
            val scheme = SCHEMES.firstOrNull { trimmed.startsWith(it) } ?: return trimmed.trimEnd('/')
            return scheme + trimmed.removePrefix(scheme).trimEnd('/')
        }

    fun check(): ServerUrlCheck {
        val url = normalized
        val scheme = SCHEMES.firstOrNull { url.startsWith(it) }
        return when {
            url.isBlank() -> ServerUrlCheck.Rejected("URL を入力してください。")

            scheme == null ->
                ServerUrlCheck.Rejected("http:// または https:// で始まる URL を入力してください。")

            // 「https://」だけ打って送られた場合。ホスト名が無いと宛先にならない。
            url.length == scheme.length -> ServerUrlCheck.Rejected("ホスト名が入力されていません。")

            else -> ServerUrlCheck.Accepted(url)
        }
    }

    private companion object {
        const val HTTP = "http://"
        const val HTTPS = "https://"

        val SCHEMES = listOf(HTTPS, HTTP)
    }
}

/**
 * [ServerUrlInput.check] の答え。
 *
 * **`Boolean` と文字列の組にしない。** 受け付けたなら整えた URL が、
 * 断ったなら理由が必ず付いてくる形にする（docs/06 §1.5）。
 */
sealed interface ServerUrlCheck {

    /** 受け付けた。[url] は整えた後の形。 */
    data class Accepted(val url: String) : ServerUrlCheck

    /** 受け付けなかった。[reason] はそのまま画面へ出す。 */
    data class Rejected(val reason: String) : ServerUrlCheck
}
