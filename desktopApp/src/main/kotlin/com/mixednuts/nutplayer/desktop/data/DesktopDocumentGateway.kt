package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path

/**
 * M3U の読み書き（docs/adr/0055）。
 *
 * Android は SAF（`content://`）だが、Windows は**ただのファイル**。
 * [DocumentRef] の中身をパス文字列として解釈するのはこの層だけで、
 * `shared` 側は最後まで中身を見ない（docs/06 §2.4 の境界）。
 *
 * **ディスクに触るので画面のスレッドで回さない。**
 */
class DesktopDocumentGateway : DocumentGateway {

    override suspend fun read(ref: DocumentRef): AppResult<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching { Files.readAllBytes(pathOf(ref)) }.fold(
                onSuccess = { AppResult.Success(it) },
                // **理由をそのまま出す。** 「読めません」だけでは直しようがない。
                onFailure = { AppResult.Failure(AppError.Unexpected(it.message ?: "読込み不可")) },
            )
        }

    override suspend fun write(ref: DocumentRef, bytes: ByteArray): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val path = pathOf(ref)
                path.parent?.let { Files.createDirectories(it) }
                Files.write(path, bytes)
                Unit
            }.fold(
                onSuccess = { AppResult.Success(Unit) },
                onFailure = { AppResult.Failure(AppError.Unexpected(it.message ?: "書込み不可")) },
            )
        }

    override suspend fun displayNameOf(ref: DocumentRef): String? =
        runCatching { pathOf(ref).fileName?.toString() }.getOrNull()

    private fun pathOf(ref: DocumentRef): Path = Path.of(ref.value)
}
