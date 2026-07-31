package com.mixednuts.nutplayer.data.preference

/**
 * トークンの保管。
 *
 * 通信層と再生層の両方から参照するため独立させている。UI 層へは渡さない
 * （domain の Session はトークンを持たない）。
 *
 * インターフェースにしているのは、実体が EncryptedSharedPreferences で
 * [android.content.Context] を要求し、ユニットテストから差し替えられないため。
 * 認証復元は起動時に必ず通る経路なので、テストできる形にしておく。
 */
interface SessionStore {

    fun readAccessToken(): String?

    fun readRefreshToken(): String?

    fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long)

    fun isAccessTokenExpired(nowEpochMs: Long): Boolean

    fun hasSession(): Boolean

    fun clear()
}
