package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

/** 起動時にセッションの有効性を確定する。結果で入口画面が決まる。 */
class RestoreSessionUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): AppResult<Session> = authRepository.restoreSession()
}
