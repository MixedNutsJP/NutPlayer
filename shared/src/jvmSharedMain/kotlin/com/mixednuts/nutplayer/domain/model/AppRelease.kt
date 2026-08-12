package com.mixednuts.nutplayer.domain.model

/**
 * サーバが公開しているアプリの版（docs/04-api-design.md §7、docs/adr/0031）。
 *
 * **比較に使うのは [versionCode] だけ。** [versionName] は表示専用で、
 * 文字列で比べると `1.10.0 < 1.9.0` になる。
 */
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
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
