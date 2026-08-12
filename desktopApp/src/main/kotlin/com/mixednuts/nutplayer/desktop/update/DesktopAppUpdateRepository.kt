package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.remote.ErrorMapper
import com.mixednuts.nutplayer.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.remote.dto.AppReleaseDto

/**
 * サーバが公開している Windows 版の版を取る（docs/adr/0054）。
 *
 * Android 版の同名クラスとほぼ同じ形だが、**あちらは Hilt の注釈を持つ**ので
 * そのままは共有できない。共有へ寄せるには Android 側の束縛を
 * `@Binds` から `@Provides` へ変える必要があり、**動いているものを触る割に
 * 減るのは 30 行**なので見送っている。
 */
class DesktopAppUpdateRepository(
    private val api: NutPlayerApi,
    private val errorMapper: ErrorMapper,
) : AppUpdateRepository {

    override suspend fun fetchLatest(): AppResult<AppRelease?> = runCatching {
        val dto = api.latestAppRelease(AppPlatform.WINDOWS.wire)

        /*
         * **頼んだものが返ってきたかを確かめる**（docs/adr/0054 決定5）。
         *
         * `platform` を知らないサーバはこの引数を黙って無視し、**APK の版情報**を
         * 返す。そのまま信じると「更新があります」と出したうえで、
         * APK を `setup.exe` として実行しに行く。`sha256` も `size_bytes` も
         * APK のものとして正しいので、**落とした後の照合では気づけない。**
         *
         * 名乗らない／別のものを名乗る応答は**更新なしとして黙って捨てる。**
         * サーバが対応するまでの間はこれが正常な状態なので、赤字にはしない。
         */
        if (dto.platform != AppPlatform.WINDOWS.wire) null else dto.toDomain()
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { throwable ->
            when (val error = errorMapper.toAppError(throwable)) {
                /*
                 * **未公開は失敗ではない。**
                 *
                 * サーバが `?platform=windows` へまだ対応していない間もここへ来る
                 * （未知の platform は 400 だが、対応前は引数が無視されて
                 * android の版が返るか、404 になる）。
                 * どちらにせよ利用者に赤字を見せる筋合いが無い。
                 */
                is AppError.NotFound -> AppResult.Success(null)
                else -> AppResult.Failure(error)
            }
        },
    )

    private fun AppReleaseDto.toDomain(): AppRelease = AppRelease(
        versionCode = versionCode,
        versionName = versionName,
        notes = notes?.takeIf { it.isNotBlank() },
        sha256 = sha256?.takeIf { it.isNotBlank() },
        sizeBytes = sizeBytes?.takeIf { it > 0 },
    )
}
