package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.data.remote.ErrorMapper
import com.mixednuts.nutplayer.data.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.data.remote.dto.AppReleaseDto
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateRepositoryImpl @Inject constructor(
    private val api: NutPlayerApi,
    private val errorMapper: ErrorMapper,
) : AppUpdateRepository {

    override suspend fun fetchLatest(): AppResult<AppRelease?> = runCatching {
        api.latestAppRelease().toDomain()
    }.fold(
        onSuccess = { AppResult.Success(it) },
        onFailure = { throwable ->
            when (val error = errorMapper.toAppError(throwable)) {
                // **未公開は失敗ではない。** サーバは何も置いていないときに 404 を返す。
                // 利用者に赤字を見せる筋合いが無いので「更新なし」に畳む。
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
