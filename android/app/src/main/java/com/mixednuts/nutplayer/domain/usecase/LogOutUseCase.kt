package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import javax.inject.Inject

/**
 * ログアウト。
 *
 * トークンの破棄に加えてライブラリキャッシュも消す。会員でなくなった端末に
 * 曲目情報を残さないため（docs/adr/0008）。音声キャッシュの破棄は再生層が持つため
 * M2 でここに追加する。
 */
class LogOutUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
) {
    suspend operator fun invoke(): AppResult<Unit> {
        val result = authRepository.logOut()
        // 通信の成否に関わらず端末側は必ず消す。
        libraryRepository.clearCache()
        return result
    }
}
