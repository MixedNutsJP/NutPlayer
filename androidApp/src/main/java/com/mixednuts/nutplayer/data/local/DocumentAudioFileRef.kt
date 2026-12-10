package com.mixednuts.nutplayer.data.local

import android.content.ContentResolver
import android.net.Uri
import com.mixednuts.nutplayer.domain.tag.AudioFileRef
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * SAF の `content://` から読む音源（docs/adr/0076 決定2）。
 *
 * **`android.net.Uri` をこのクラスの外へ出さない**（docs/06 §2.4）。
 * `shared` は Android を一切 import しないので（docs/adr/0037）、
 * 外に見せるのは文字列の [uriString] だけ。`AndroidDocumentGateway` と同じ作り。
 *
 * 大きさと名前は**走査のときに1度だけ**取ってある（`DocumentTreeWalker` が
 * 1ディレクトリ1クエリでまとめて読む）。ここで問い合わせ直さない。
 */
class DocumentAudioFileRef(
    private val resolver: ContentResolver,
    /** `content://…`。**再生の `MediaItem` にもこの値を渡す**（決定6）。 */
    val uriString: String,
    override val fileName: String,
    override val sizeBytes: Long,
) : AudioFileRef {

    /**
     * 開く。**開けなければ投げる** — 読み手が `runCatching` で受けて null にする
     * （docs/adr/0070 決定6「投げないこと」は読み手の責任）。
     */
    override fun openStream(): InputStream =
        resolver.openInputStream(Uri.parse(uriString))
            ?: throw FileNotFoundException(uriString)
}
