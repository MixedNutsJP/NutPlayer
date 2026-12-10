package com.mixednuts.nutplayer.desktop.data

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * 音声キャッシュの鍵と、それが**作りたてかどうか**
 * （docs/adr/0069 決定3）。
 *
 * [isFresh] が true なら、手元のキャッシュは**別の鍵で暗号化されている**ので読めない。
 * 呼び出し側は丸ごと捨てること。落とし直せるものなので失っても困らない。
 */
class CacheKey(val secret: SecretKey, val isFresh: Boolean)

/**
 * 音声キャッシュの鍵を持つ（docs/adr/0069 決定3）。
 *
 * 256bit の乱数を**端末ごとに1つ**作り、**DPAPI で保護して**置く（[DataProtection]）。
 * 置き場は `%LOCALAPPDATA%\NutPlayer\cache.key`。
 *
 * **鍵を焼き込まない。** 配布物からもソースからも読めるものを鍵にすると、
 * 暗号化した意味が無くなる（docs/adr/0069 の却下案）。
 *
 * 読めなければ**黙って作り直す。** 別の利用者が書いたもの、別の PC から
 * 持って来たもの、壊れたもの —— どれも「キャッシュが読めない」で済む話で、
 * 起動を止めるほどのことではない。
 */
class CacheKeyStore(private val storage: FileStore = DesktopStorage) {

    /**
     * 読む。無ければ作って置く。
     *
     * **作りたてのときは [CacheKey.isFresh] が true になる。**
     * これを見落とすと、古い鍵で暗号化されたキャッシュを新しい鍵で復号し、
     * **雑音を再生する。** 落ちないので気づきにくい。
     */
    fun loadOrCreate(): CacheKey {
        val existing = storage.read(FILE_NAME)
            ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            ?.let(DataProtection::unprotect)
            ?.takeIf { it.size == KEY_BYTES }

        if (existing != null) {
            return CacheKey(SecretKeySpec(existing, ALGORITHM), isFresh = false)
        }

        val created = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        storage.write(FILE_NAME, Base64.getEncoder().encodeToString(DataProtection.protect(created)))
        return CacheKey(SecretKeySpec(created, ALGORITHM), isFresh = true)
    }

    private companion object {

        const val FILE_NAME = "cache.key"

        /** AES-256。 */
        const val KEY_BYTES = 32

        const val ALGORITHM = "AES"
    }
}
