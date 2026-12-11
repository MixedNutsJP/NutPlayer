package com.mixednuts.nutplayer.openfile

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * `ACTION_VIEW` で渡された音源（docs/adr/0079 決定6）。
 *
 * **`DocumentsContract` を使わない。** あれは SAF の木を歩くためのもので、
 * 外から渡される URI は**木の一部とは限らない**
 * （ダウンロード提供者・メールの添付・他アプリの `FileProvider`）。
 * 名前と大きさは `OpenableColumns` で引く — **どの提供者でも答える決まりの列。**
 *
 * **`android.net.Uri` をこのクラスの外へ出さない**（docs/06 §2.4）。
 *
 * ## 名前が取れないことがある
 *
 * 提供者が `DISPLAY_NAME` を返さないことがある。
 * **そのときは URI の最後の区切り以降を使う。** 拡張子が読めないと
 * タグの読み手を選べず、曲名も付かないので、黙って空にしない。
 */
class ContentAudioFileRef(
    private val resolver: ContentResolver,
    val uriString: String,
) : AudioFileRef {

    private val uri: Uri = Uri.parse(uriString)

    private val queried: Pair<String?, Long> by lazy { query() }

    override val fileName: String
        get() = queried.first?.takeIf { it.isNotBlank() } ?: fallbackName()

    override val sizeBytes: Long get() = queried.second

    override fun openStream(): InputStream =
        resolver.openInputStream(uri) ?: throw FileNotFoundException(uriString)

    /**
     * 名前と大きさを**1度のクエリで**取る。
     *
     * **失敗しても投げない。** 名前が無ければ URI から当て、
     * 大きさが無ければ 0（MP3 の尺が出ないだけ）。
     */
    private fun query(): Pair<String?, Long> = runCatching {
        resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null to 0L
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
            name to size
        } ?: (null to 0L)
    }.getOrDefault(null to 0L)

    /** 提供者が名前を返さないとき。**拡張子だけでも拾えれば読み手が選べる。** */
    private fun fallbackName(): String =
        uriString.substringAfterLast('/').substringBefore('?').ifBlank { UNKNOWN_NAME }

    private companion object {
        val PROJECTION = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        const val UNKNOWN_NAME = "不明な曲"
    }
}
