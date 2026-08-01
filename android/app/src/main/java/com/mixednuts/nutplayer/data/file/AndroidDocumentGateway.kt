package com.mixednuts.nutplayer.data.file

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SAF の実装。**`android.net.Uri` はこのクラスの外へ出さない**（docs/06 §2.4）。
 *
 * 権限は増やさない。SAF はユーザーが選んだファイルにしか触らないため、
 * `READ_EXTERNAL_STORAGE` 等は不要（`AndroidManifest.xml` は無変更）。
 */
@Singleton
class AndroidDocumentGateway @Inject constructor(
    @ApplicationContext private val context: Context,
) : DocumentGateway {

    override suspend fun read(ref: DocumentRef): AppResult<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatchingIo("読み込み") {
                context.contentResolver.openInputStream(Uri.parse(ref.value))
                    ?.use { it.readBytes() }
                    ?: throw IOException("ファイルを開けませんでした")
            }
        }

    override suspend fun write(ref: DocumentRef, bytes: ByteArray): AppResult<Unit> =
        withContext(Dispatchers.IO) {
            runCatchingIo("書き込み") {
                // **"wt" にするのが要点。** "w" だけだと truncate されず、
                // 短い内容で上書きしたときに前の内容が末尾に残る（SAF の落とし穴）。
                context.contentResolver.openOutputStream(Uri.parse(ref.value), "wt")
                    ?.use { it.write(bytes) }
                    ?: throw IOException("ファイルに書き込めませんでした")
            }
        }

    override suspend fun displayNameOf(ref: DocumentRef): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                Uri.parse(ref.value),
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private inline fun <T> runCatchingIo(what: String, block: () -> T): AppResult<T> = try {
        AppResult.Success(block())
    } catch (error: IOException) {
        AppResult.Failure(AppError.Unexpected("$what に失敗しました: ${error.message}"))
    } catch (error: SecurityException) {
        // ユーザーが選び直す前に権限が失効した場合。
        AppResult.Failure(AppError.Unexpected("$what に失敗しました: 権限がありません"))
    }
}
