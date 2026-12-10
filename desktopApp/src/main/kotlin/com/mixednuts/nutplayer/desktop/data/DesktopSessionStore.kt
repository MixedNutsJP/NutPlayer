package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.auth.SessionStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference

/**
 * トークンの保管（docs/adr/0041、docs/adr/0069 決定1）。
 *
 * Android は EncryptedSharedPreferences で暗号化するが、**Windows には同じものが無い。**
 * **DPAPI で利用者に紐づけて暗号化する**（[DataProtection]）。
 * ADR-0041 決定4 が「やっていない」と明記していた穴は、ここで塞がった。
 *
 * ファイルに入るのは **DPAPI の暗号文を Base64 にしたもの**で、JSON ではない。
 * **その Windows 利用者でなければ復号できない**が、
 * **本人からは守れない**（docs/adr/0069 決定5。鍵を持つのはアプリのため）。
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

        /*
         * **暗号化できなければ投げる**（[DataProtection.protect]）。
         * 黙って平文で書くと、暗号化したつもりの平文が残る。
         * 「守られている」と思って扱う分、いまより悪い。
         */
        val sealed = DataProtection.protect(
            json.encodeToString(Stored.serializer(), stored).toByteArray(Charsets.UTF_8),
        )
        DesktopStorage.write(FILE_NAME, Base64.getEncoder().encodeToString(sealed))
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

    /**
     * 読む。**何が入っていても「セッション無し」に落とす。投げない。**
     *
     * ここで落ちると起動できなくなる。落とす先は3つとも同じで、区別しても仕方がない。
     *
     * - **暗号化前の版が書いた平文の JSON**（Base64 として読めない）
     * - 別の利用者・別の PC が書いたもの（復号できない）
     * - 単に壊れたもの
     *
     * 落ちた先はログイン画面で、入り直せば直る。
     */
    private fun load(): Stored? =
        DesktopStorage.read(FILE_NAME)
            ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            ?.let(DataProtection::unprotect)
            ?.let {
                runCatching {
                    json.decodeFromString(Stored.serializer(), it.toString(Charsets.UTF_8))
                }.getOrNull()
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
