package com.mixednuts.nutplayer.data.update

import android.content.Context
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.di.Authenticated
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 更新用 APK を落とす（docs/adr/0031）。
 *
 * **data 層と同じ認証付き OkHttpClient を使う。** `PlayerDataSourceFactory` と同じ理由で、
 * トークンの付与とリフレッシュをここで作り直さない。
 */
@Singleton
class ApkDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    @Authenticated private val okHttpClient: OkHttpClient,
    private val settings: SettingsDataStore,
) {

    /**
     * 落とし終えた APK を返す。[onProgress] は 0.0〜1.0、長さ不明なら負値。
     *
     * **落とす先は cacheDir。** OS がインストールを終えれば用済みで、
     * 空き容量が逼迫すれば消えてよい。消えても次回落とし直せる。
     */
    suspend fun download(
        release: AppRelease,
        onProgress: (Float) -> Unit,
    ): AppResult<File> = withContext(Dispatchers.IO) {
        runCatching {
            val base = settings.readServerBaseUrl().trimEnd('/')
            val request = Request.Builder().url("$base$DOWNLOAD_PATH").build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext AppResult.Failure(httpError(response.code))
                }
                val body = response.body ?: return@withContext AppResult.Failure(
                    AppError.Unexpected("empty body"),
                )

                // 途中で落ちた前回分を掴まないよう、毎回作り直す。
                val target = File(directory(), FILE_NAME)
                val expected = release.sizeBytes ?: body.contentLength().takeIf { it > 0 }

                val digest = MessageDigest.getInstance("SHA-256")
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            copied += read
                            onProgress(expected?.let { copied.toFloat() / it } ?: -1f)
                        }
                    }
                }

                // **破損していたら渡さない。** 署名検証は OS がやるが、
                // 途中で切れた APK を渡すと利用者には「壊れています」としか出ない。
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (release.sha256 != null && !release.sha256.equals(actual, ignoreCase = true)) {
                    target.delete()
                    return@withContext AppResult.Failure(
                        AppError.Unexpected("checksum mismatch"),
                    )
                }
                AppResult.Success(target)
            }
        }.getOrElse { AppResult.Failure(AppError.Network(it.message ?: "download failed")) }
    }

    /** 直近に落とした APK。無ければ null。 */
    fun downloadedFile(): File? = File(directory(), FILE_NAME).takeIf { it.isFile }

    private fun directory(): File =
        File(context.cacheDir, DIR_NAME).apply { mkdirs() }

    private fun httpError(code: Int): AppError = when (code) {
        401 -> AppError.Unauthorized
        404 -> AppError.NotFound("app")
        in 500..599 -> AppError.Server(code)
        else -> AppError.Unexpected("http $code")
    }

    private companion object {
        const val DOWNLOAD_PATH = "/api/v1/app/download"
        const val DIR_NAME = "update"
        const val FILE_NAME = "NutPlayer-update.apk"
        const val BUFFER_BYTES = 64 * 1024
    }
}
