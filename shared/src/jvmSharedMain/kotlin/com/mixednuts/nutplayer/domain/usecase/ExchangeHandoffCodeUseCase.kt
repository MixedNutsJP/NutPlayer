package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

/**
 * 招待リンクからの引き継ぎログイン（docs/adr/0021）。
 *
 * **ここに再試行を書かないこと。** コードは1回限りで、2回目は必ず 401 になる。
 * 失敗したときの復帰手段は「招待ページを開き直してもらう」だけ。
 */
class ExchangeHandoffCodeUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(code: HandoffCode): AppResult<User> =
        authRepository.exchangeHandoffCode(code)
}
