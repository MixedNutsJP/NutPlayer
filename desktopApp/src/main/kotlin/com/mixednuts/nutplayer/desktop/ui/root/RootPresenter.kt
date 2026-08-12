package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 起動時にどの画面を出すかを決める（docs/adr/0042）。
 *
 * Android 版の `RootViewModel` と同じ役目。**保存済みのトークンがあれば
 * ログイン画面を挟まない**（docs/adr/0008）。
 *
 * 判断の順序:
 *
 * 1. 接続先が未設定 → ログイン画面（接続先の入力も兼ねる）
 * 2. トークンが無い → ログイン画面
 * 3. トークンがある → `GET /auth/me` で確かめ、通れば同期して一覧へ
 */
class RootPresenter(
    private val auth: AuthRepository,
    private val library: LibraryRepository,
    private val logOut: LogOutUseCase,
    private val sessionStore: SessionStore,
    private val readServerUrl: suspend () -> String,
    private val scope: CoroutineScope,
) : SessionEnder {
    private val _uiState = MutableStateFlow<RootUiState>(RootUiState.Starting)
    val uiState: StateFlow<RootUiState> = _uiState.asStateFlow()

    init {
        scope.launch { decide() }
    }

    private suspend fun decide() {
        if (readServerUrl().isBlank() || !sessionStore.hasSession()) {
            _uiState.value = RootUiState.SignedOut(error = null)
            return
        }

        _uiState.value = RootUiState.Restoring
        when (val restored = auth.restoreSession()) {
            is AppResult.Failure -> _uiState.value = RootUiState.SignedOut(restored.error)
            is AppResult.Success -> when (restored.value) {
                Session.Unauthenticated -> _uiState.value = RootUiState.SignedOut(error = null)
                is Session.Authenticated -> syncThenShow()
            }
        }
    }

    /** ログイン画面から呼ばれる。認証が済んだ直後の続き。 */
    fun onSignedIn() {
        scope.launch { syncThenShow() }
    }

    /**
     * 同期してから一覧を出す。
     *
     * **同期に失敗しても一覧は出す。** 1,967 曲の取得が落ちたときに
     * 画面ごと出さないのは過剰で、空の一覧と理由を見せる方が扱える。
     */
    private suspend fun syncThenShow() {
        _uiState.value = RootUiState.Syncing
        val summary = library.sync()
        _uiState.value = RootUiState.Ready(
            syncError = (summary as? AppResult.Failure)?.error,
            syncedCount = (summary as? AppResult.Success)?.value?.updatedCount ?: 0,
        )
    }

    /**
     * ログアウト（docs/adr/0056）。
     *
     * **`LogOutUseCase` に任せる。** ここで `auth.logOut()` と `clearCache()` を
     * 並べていた頃は**再生が止まらず**、認証を失った URL を掴んだまま鳴り続けていた。
     * Android 版と同じ道具を通せば、止め忘れは起きない。
     */
    override suspend fun endSession(betweenLogOutAndLogin: suspend () -> Unit) {
        logOut()
        betweenLogOutAndLogin()
        _uiState.value = RootUiState.SignedOut(error = null)
    }
}

/** 起動直後に出す画面の候補。**「読み込み中かつエラー」を作らない**（docs/06 §1.5）。 */
sealed interface RootUiState {

    /** 判断がまだ終わっていない。ごく短い。 */
    data object Starting : RootUiState

    /** 保存済みトークンを確かめている。 */
    data object Restoring : RootUiState

    data class SignedOut(val error: AppError?) : RootUiState

    data object Syncing : RootUiState

    /** 一覧を出せる状態。同期が失敗していても出す。 */
    data class Ready(val syncError: AppError?, val syncedCount: Int) : RootUiState
}
