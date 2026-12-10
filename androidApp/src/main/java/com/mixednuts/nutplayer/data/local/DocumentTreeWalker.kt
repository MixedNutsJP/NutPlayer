package com.mixednuts.nutplayer.data.local

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.mixednuts.nutplayer.local.AudioFileWalker
import com.mixednuts.nutplayer.local.WalkedFile

/**
 * SAF で選んだフォルダを歩く（docs/adr/0076 決定1・3）。
 *
 * **パスでは歩けない。** targetSdk 35 のスコープドストレージで、
 * `java.nio.file` は**コンパイルは通るが読めない**（docs/adr/0076 背景2）。
 * 利用者が `ACTION_OPEN_DOCUMENT_TREE` で選んだ木だけを、
 * `DocumentsContract` 越しに見る。
 *
 * ## **1ディレクトリ1クエリ**にまとめる
 *
 * ファイルごとに `query` を投げると**URI の数だけ IPC が走る。**
 * `buildChildDocumentsUriUsingTree` で子をまとめて引き、
 * 名前・大きさ・更新時刻・種別・id を**1度のカーソルで**取る。
 *
 * ## `android.net.Uri` を外へ出さない
 *
 * 外へ返すのは [WalkedFile]（`shared` の型）で、
 * 中の [DocumentAudioFileRef] が文字列として URI を抱える（docs/06 §2.4）。
 */
class DocumentTreeWalker(
    private val resolver: ContentResolver,
    /** `ACTION_OPEN_DOCUMENT_TREE` で得た tree URI。 */
    private val treeUriString: String,
    /** 拾う拡張子（小文字・ドット無し）。 */
    private val audioExtensions: Set<String>,
) : AudioFileWalker {

    /**
     * **遅延列で返す。** 走査は曲数ぶんのタグ読みを伴うので、
     * 全部集めてから返すと最初の1件までが遠くなる。
     */
    override fun walk(): Sequence<WalkedFile> = sequence {
        val tree = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return@sequence
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return@sequence

        yieldAll(walkInto(tree, rootId, relativePrefix = ""))
    }

    /**
     * 1ディレクトリぶん。**見つけたフォルダは再帰する。**
     *
     * 深さ優先。順序は決めない（並べるのは `InMemoryLibrary` の仕事）。
     */
    private fun walkInto(
        tree: Uri,
        documentId: String,
        relativePrefix: String,
    ): Sequence<WalkedFile> = sequence {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)

        /*
         * **読めないフォルダは飛ばす**（docs/adr/0076 決定3）。
         * 権限の無いフォルダが1つあるだけでライブラリ全体が出ない、
         * という状態を作らない。
         */
        val cursor = runCatching {
            resolver.query(children, PROJECTION, null, null, null)
        }.getOrNull() ?: return@sequence

        /*
         * **先に全部読み切ってからカーソルを閉じる。**
         *
         * 遅延列の中でカーソルを開いたままにすると、呼ぶ側が途中で
         * 列を捨てたときに閉じ損なう。1ディレクトリぶんは高々数百件。
         */
        val rows = cursor.use { c ->
            val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modifiedIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (idIndex < 0 || nameIndex < 0 || mimeIndex < 0) return@use emptyList()

            buildList {
                while (c.moveToNext()) {
                    add(
                        Row(
                            documentId = c.getString(idIndex) ?: continue,
                            name = c.getString(nameIndex) ?: continue,
                            mimeType = c.getString(mimeIndex).orEmpty(),
                            sizeBytes = if (sizeIndex >= 0) c.getLong(sizeIndex) else 0L,
                            lastModifiedMillis = if (modifiedIndex >= 0) c.getLong(modifiedIndex) else 0L,
                        ),
                    )
                }
            }
        }

        for (row in rows) {
            val relativePath = if (relativePrefix.isEmpty()) row.name else "$relativePrefix/${row.name}"

            if (row.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                yieldAll(walkInto(tree, row.documentId, relativePath))
                continue
            }

            // **拡張子は名前から取る。** 相対パスから取ると、点を含む
            // フォルダ名（`… Chapter.07`）で取り違える（docs/adr/0076 決定3）。
            if (row.name.substringAfterLast('.', "").lowercase() !in audioExtensions) continue

            yield(
                WalkedFile(
                    relativePath = relativePath,
                    sizeBytes = row.sizeBytes,
                    lastModifiedMillis = row.lastModifiedMillis,
                    ref = DocumentAudioFileRef(
                        resolver = resolver,
                        uriString = DocumentsContract
                            .buildDocumentUriUsingTree(tree, row.documentId)
                            .toString(),
                        fileName = row.name,
                        sizeBytes = row.sizeBytes,
                    ),
                ),
            )
        }
    }

    /** カーソル1行。**`Uri` を持たない**ので外へ漏れない。 */
    private data class Row(
        val documentId: String,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    )

    private companion object {

        /**
         * 1度に取る列（docs/adr/0076 決定3）。
         *
         * **足りないものを後から引き直さない。** 1列足すたびに
         * ファイル数ぶんの往復が増える。
         */
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}
