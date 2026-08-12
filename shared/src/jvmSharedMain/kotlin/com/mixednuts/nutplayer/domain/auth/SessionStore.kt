package com.mixednuts.nutplayer.domain.auth

/**
 * トークンの保管。
 *
 * 通信層と再生層の両方から参照するため独立させている。UI 層へは渡さない
 * （domain の Session はトークンを持たない）。
 *
 * インターフェースにしているのは、保管の実体がプラットフォームごとに違うため
 * （Android は EncryptedSharedPreferences で Context を要求し、テストから差し替えられない）。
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
