package com.mixednuts.nutplayer.data.remote

import com.mixednuts.nutplayer.data.remote.dto.ErrorEnvelopeDto
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.result.ForbiddenReason
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 通信の例外を [AppError] へ変換する。
 *
 * try/catch は data 層の境界だけに置き、domain より上へ例外を出さない
 * （docs/06-coding-standards.md §1.4）。
 */
@Singleton
class ErrorMapper @Inject constructor(private val json: Json) {

    fun toAppError(throwable: Throwable): AppError = when (throwable) {
        is HttpException -> fromHttp(throwable)
        is IOException -> AppError.Network(throwable.message ?: "connection failed")
        else -> AppError.Unexpected(throwable.message ?: throwable::class.simpleName.orEmpty())
    }

    private fun fromHttp(exception: HttpException): AppError {
        val code = readErrorCode(exception)
        return when (exception.code()) {
            HTTP_UNAUTHORIZED -> AppError.Unauthorized
            HTTP_FORBIDDEN -> AppError.Forbidden(toForbiddenReason(code))
            HTTP_NOT_FOUND -> AppError.NotFound(code ?: "resource")
            HTTP_TOO_MANY_REQUESTS -> AppError.RateLimited
            in HTTP_SERVER_ERROR_RANGE -> AppError.Server(exception.code())
            else -> AppError.Unexpected("http ${exception.code()} ${code.orEmpty()}")
        }
    }

    private fun readErrorCode(exception: HttpException): String? = runCatching {
        val body = exception.response()?.errorBody()?.string().orEmpty()
        if (body.isBlank()) return@runCatching null
        json.decodeFromString(ErrorEnvelopeDto.serializer(), body).error.code
    }.getOrNull()

    private fun toForbiddenReason(code: String?): ForbiddenReason = when (code) {
        "account_disabled" -> ForbiddenReason.ACCOUNT_DISABLED
        "forbidden" -> ForbiddenReason.NO_PERMISSION
        else -> ForbiddenReason.UNKNOWN
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_NOT_FOUND = 404
        const val HTTP_TOO_MANY_REQUESTS = 429
        val HTTP_SERVER_ERROR_RANGE = 500..599
    }
}

/** data 層の境界で使う共通ラッパ。 */
suspend inline fun <T> ErrorMapper.runCatchingApi(block: () -> T): AppResult<T> = try {
    AppResult.Success(block())
} catch (throwable: Throwable) {
    if (throwable is kotlinx.coroutines.CancellationException) throw throwable
    AppResult.Failure(toAppError(throwable))
}
