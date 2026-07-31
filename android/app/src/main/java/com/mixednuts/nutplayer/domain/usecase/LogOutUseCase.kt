package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

/**
 * ログアウト。
 *
 * トークンの破棄に加えて再生を停止し、ライブラリキャッシュも消す。
 * 会員でなくなった端末に曲目情報を残さないため（docs/adr/0008）。
 */
class LogOutUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val playbackController: PlaybackController,
) {
    suspend operator fun invoke(): AppResult<Unit> {
        val result = authRepository.logOut()
        // 通信の成否に関わらず端末側は必ず消す。
        // 再生を先に止めないと、認証を失った URL を掴んだまま鳴り続ける。
        playbackController.stopAndClear()
        libraryRepository.clearCache()
        return result
    }
}
