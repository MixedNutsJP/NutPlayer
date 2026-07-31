package com.mixednuts.nutplayer.data.preference

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * トークンの保管。
 *
 * 通信層と再生層の両方から参照するため独立させている。UI 層へは渡さない
 * （domain の Session はトークンを持たない）。
 */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext context: Context) {

    private val preferences: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        FILE_NAME,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun readAccessToken(): String? = preferences.getString(KEY_ACCESS_TOKEN, null)

    fun readRefreshToken(): String? = preferences.getString(KEY_REFRESH_TOKEN, null)

    fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) {
        preferences.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_EXPIRES_AT, expiresAtEpochMs)
            .apply()
    }

    fun isAccessTokenExpired(nowEpochMs: Long): Boolean {
        val expiresAt = preferences.getLong(KEY_EXPIRES_AT, 0L)
        return expiresAt <= nowEpochMs
    }

    fun hasSession(): Boolean = readRefreshToken() != null

    fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val FILE_NAME = "nutplayer_session"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "access_token_expires_at"
    }
}
