package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.auth.SessionStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicReference

/**
 * トークンの保管（docs/adr/0041）。
 *
 * Android は EncryptedSharedPreferences で暗号化するが、**Windows には同じものが無い。**
 * いまは平文のファイルに置いている。
 *
 * > **これは弱い。** 同じ利用者として動くプログラムなら読める。
 * > Windows なら DPAPI（`CryptProtectData`）で利用者に紐づけて暗号化できるので、
 * > FFM で呼ぶ余地はある。**やる前に「やっていない」と明記しておく**（docs/adr/0041 決定4）。
 *
 * 読みは通信のたびに走る（`AuthInterceptor`）ので、**メモリ上に持って毎回ファイルを開かない**。
 * 共有可変状態は `val` の [AtomicReference] 1つに閉じる（docs/07 §9 と同じ考え方）。
 */
class DesktopSessionStore(
    private val json: Json = Json { ignoreUnknownKeys = true },
) : SessionStore {

    private val cache = AtomicReference(load())

    override fun readAccessToken(): String? = cache.get()?.accessToken

    override fun readRefreshToken(): String? = cache.get()?.refreshToken

    override fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) {
        val stored = Stored(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochMs = expiresAtEpochMs,
        )
        cache.set(stored)
        DesktopStorage.write(FILE_NAME, json.encodeToString(Stored.serializer(), stored))
    }

    /**
     * 期限切れか。**判定できないときは切れている扱いにする。**
     * 手元の時計を信じて期限内と誤判定すると、通信のたびに 401 を踏むことになる。
     */
    override fun isAccessTokenExpired(nowEpochMs: Long): Boolean {
        val stored = cache.get() ?: return true
        return stored.expiresAtEpochMs <= nowEpochMs
    }

    override fun hasSession(): Boolean = cache.get()?.refreshToken.isNullOrBlank().not()

    override fun clear() {
        cache.set(null)
        DesktopStorage.delete(FILE_NAME)
    }

    private fun load(): Stored? =
        DesktopStorage.read(FILE_NAME)?.let {
            // 壊れたファイルは「セッション無し」に落とす。ここで落ちると起動できなくなる。
            runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull()
        }

    @Serializable
    private data class Stored(
        val accessToken: String,
        val refreshToken: String,
        val expiresAtEpochMs: Long,
    )

    private companion object {
        const val FILE_NAME = "session.json"
    }
}
