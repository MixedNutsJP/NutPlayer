package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveSessionUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    operator fun invoke(): Flow<Session> = authRepository.observeSession()
}
