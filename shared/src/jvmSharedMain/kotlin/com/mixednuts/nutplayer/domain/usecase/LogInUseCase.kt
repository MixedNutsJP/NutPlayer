package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

class LogInUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val deviceNameProvider: DeviceNameProvider,
) {
    suspend operator fun invoke(credentials: Credentials): AppResult<User> =
        authRepository.logIn(credentials, deviceNameProvider.deviceName)
}

/**
 * 端末名の供給口。domain を Android 非依存に保つため、
 * android.os.Build への参照は data 層の実装側に置く。
 */
interface DeviceNameProvider {
    val deviceName: String
}
