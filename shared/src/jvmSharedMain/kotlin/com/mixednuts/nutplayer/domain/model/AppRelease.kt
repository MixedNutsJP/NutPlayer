package com.mixednuts.nutplayer.domain.model

/**
 * 公開されているアプリの版（docs/adr/0075 決定5）。
 *
 * **比較に使うのは [versionCode] だけ。** [versionName] は表示専用で、
 * 文字列で比べると `1.10.0 < 1.9.0` になる。
 *
 * 出どころは **GitHub Releases**。自前サーバの `/api/v1/app/latest` から
 * 移した（docs/adr/0031 / 0054 の経路を破棄）。
 */
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    /**
     * 配布物の在りか（docs/adr/0075 決定5）。
     *
     * **経路を定数で組み立てない。** 以前は接続先 + `/api/v1/app/download` だったが、
     * GitHub の資産 URL はリリースごとに変わるので**応答が持ってくる値を使う。**
     *
     * `objects.githubusercontent.com` へ 302 するので、
     * **叩く側はリダイレクトを追うこと**（決定6）。
     */
    val downloadUrl: String,
    /** 更新内容の短い説明。サーバ側で任意。 */
    val notes: String?,
    /** 落とした APK の破損検出に使う。無ければ検証しない。 */
    val sha256: String?,
    /** 進捗表示に使う。無ければ不定として扱う。 */
    val sizeBytes: Long?,
) {
    /**
     * 入っている版より新しいか。
     *
     * **等しいときは新しくない。** 同じ版を配り直したときに
     * 「更新があります」と出し続けない。
     */
    fun isNewerThan(installedVersionCode: Int): Boolean = versionCode > installedVersionCode
}
