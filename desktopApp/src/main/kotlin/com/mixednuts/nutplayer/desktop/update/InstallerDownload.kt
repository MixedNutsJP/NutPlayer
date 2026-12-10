package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.model.AppRelease
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize

/**
 * インストーラを落として**中身を確かめる**（docs/adr/0054 決定3）。
 *
 * **照合に通らなければ実行しない。** インストーラは任意のコードを走らせるので、
 * 音源のキャッシュ（docs/adr/0043）より厳しく扱う。壊れたものを走らせるより、
 * 更新できないほうがまだよい。
 *
 * 取得元は **GitHub Releases の資産**（docs/adr/0075 決定5）。
 * 以前は接続先 + `/api/v1/app/download` を組み立てていたが、
 * **資産の URL はリリースごとに変わる**ので応答が持ってきた値を使う。
 */
class InstallerDownload(
    /**
     * **素のクライアントを渡すこと**（docs/adr/0075 決定6）。
     *
     * `AuthInterceptor` が載っていると NutStream のトークンが GitHub へ飛び、
     * `ServerUrlInterceptor` が載っていると宛先が利用者のサーバへ書き換わる。
     * **リダイレクトの追従は要る**（資産 URL は 302 する）。
     */
    private val client: OkHttpClient,
    private val directory: Path,
) {
    /**
     * 落とし切って置き場のパスを返す。**照合に失敗したら消して null。**
     *
     * [onProgress] は 0.0〜1.0。長さが分からなければ呼ばない
     * （進捗を装って動かないバーを出すより、出さないほうがよい）。
     */
    fun fetch(release: AppRelease, onProgress: (Float) -> Unit): Path? {
        Files.createDirectories(directory)

        val target = directory.resolve("NutPlayer_v${release.versionName}_setup.exe")

        /*
         * **書き途中のものを本物の名前で置かない。**
         * 途中で落ちたときに「揃っている」と誤認して実行しかねない
         * （docs/adr/0043 の `.part` と同じ考え方）。
         */
        val partial = directory.resolve("${target.fileName}.part")
        partial.deleteIfExists()

        val request = Request.Builder().url(release.downloadUrl).build()

        val digest = MessageDigest.getInstance("SHA-256")

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null

            val total = release.sizeBytes ?: body.contentLength().takeIf { it > 0 }

            body.byteStream().use { source ->
                Files.newOutputStream(partial).use { sink ->
                    copyAll(source, sink, digest, ByteArray(BUFFER_BYTES), total, 0L, onProgress)
                }
            }
        }

        if (!verify(partial, release, digest)) {
            partial.deleteIfExists()
            return null
        }

        Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING)
        return target
    }

    /**
     * 読み切るまで写す。**進んだ量は引数で持ち回る**（`var` を使わない。
     * docs/06-coding-standards.md §1）。
     */
    private tailrec fun copyAll(
        source: InputStream,
        sink: OutputStream,
        digest: MessageDigest,
        buffer: ByteArray,
        total: Long?,
        copied: Long,
        onProgress: (Float) -> Unit,
    ) {
        val read = source.read(buffer)
        if (read < 0) return

        sink.write(buffer, 0, read)
        digest.update(buffer, 0, read)

        val next = copied + read
        if (total != null) onProgress((next.toFloat() / total).coerceIn(0f, 1f))

        return copyAll(source, sink, digest, buffer, total, next, onProgress)
    }

    /**
     * **大きさと sha256 の両方を見る。**
     *
     * `sha256` は `SHA256SUMS` を上げ忘れると無い（docs/adr/0075 決定8）。
     * その場合でも大きさは見る。**何も確かめずに実行しない。**
     */
    private fun verify(file: Path, release: AppRelease, digest: MessageDigest): Boolean {
        val expectedSize = release.sizeBytes
        if (expectedSize != null && file.fileSize() != expectedSize) return false

        val expectedHash = release.sha256 ?: return expectedSize != null
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(expectedHash, ignoreCase = true)
    }

    /** 古い落とし物を片付ける。**溜め込む理由が無い。** */
    fun forgetOthers(keep: Path?) {
        if (!Files.isDirectory(directory)) return
        Files.newDirectoryStream(directory).use { entries ->
            entries.filter { it != keep }.forEach { runCatching { it.deleteIfExists() } }
        }
    }

    private companion object {
        const val BUFFER_BYTES = 1 shl 16
    }
}
