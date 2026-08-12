package com.mixednuts.nutplayer.domain.file

import com.mixednuts.nutplayer.domain.result.AppResult

/**
 * SAF で選ばれたファイルの読み書き。**実装だけが Android を知る。**
 *
 * インターフェースを domain に置くのは、UseCase をフェイクでテストするため
 * （docs/adr/0007 と同じ狙い）。
 */
interface DocumentGateway {

    suspend fun read(ref: DocumentRef): AppResult<ByteArray>

    suspend fun write(ref: DocumentRef, bytes: ByteArray): AppResult<Unit>

    /** 表示名。取れなければ null。インポート時のプレイリスト名に使う。 */
    suspend fun displayNameOf(ref: DocumentRef): String?
}
