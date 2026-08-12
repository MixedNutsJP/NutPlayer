package com.mixednuts.nutplayer.data.preference

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.mixednuts.nutplayer.domain.auth.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 端末上の実装。AES-256 で暗号化した SharedPreferences に保存する。 */
@Singleton
class EncryptedSessionStore @Inject constructor(
    @ApplicationContext context: Context,
) : SessionStore {

    private val preferences: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        FILE_NAME,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun readAccessToken(): String? = preferences.getString(KEY_ACCESS_TOKEN, null)

    override fun readRefreshToken(): String? = preferences.getString(KEY_REFRESH_TOKEN, null)

    override fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) {
        preferences.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_EXPIRES_AT, expiresAtEpochMs)
            .apply()
    }

    override fun isAccessTokenExpired(nowEpochMs: Long): Boolean =
        preferences.getLong(KEY_EXPIRES_AT, 0L) <= nowEpochMs

    override fun hasSession(): Boolean = readRefreshToken() != null

    override fun clear() {
        preferences.edit().clear().apply()
    }

    private companion object {
        const val FILE_NAME = "nutplayer_session"
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EXPIRES_AT = "access_token_expires_at"
    }
}
