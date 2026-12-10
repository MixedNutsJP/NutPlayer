package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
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
 * 起動時にどの画面を出すかを決める（docs/adr/0042・0070 決定5）。
 *
 * Android 版の `RootViewModel` と同じ役目。**保存済みのトークンがあれば
 * ログイン画面を挟まない**（docs/adr/0008）。
 *
 * 判断の順序:
 *
 * 1. **出所が未選択 → 選択画面**（docs/adr/0070 決定5）
 * 2. オフライン → 音源ルートがあれば取り込んで一覧へ。無ければ選択画面
 * 3. オンライン・接続先が未設定 → ログイン画面（接続先の入力も兼ねる）
 * 4. オンライン・トークンが無い → ログイン画面
 * 5. オンライン・トークンがある → `GET /auth/me` で確かめ、通れば同期して一覧へ
 *
 * **1 を先頭に置くのが肝。** 接続先の有無を先に見ると、
 * オフラインで使いたい人にログイン画面を見せることになる。
 */
class RootPresenter(
    private val auth: AuthRepository,
    /**
     * いま選ばれている出所のライブラリ。
     *
     * **出所を切り替えると差し替わる**ので、都度読む（組み立ては `AppComponent`）。
     */
    private val library: () -> LibraryRepository,
    private val logOut: LogOutUseCase,
    private val sessionStore: SessionStore,
    private val readServerUrl: suspend () -> String,
    /** 保存済みの出所。**null は「まだ選んでいない」。** */
    private val readLibrarySource: () -> LibrarySource?,
    /** 出所を選んだときに呼ぶ。保存と組み替えは呼び出し側（`AppComponent`）。 */
    private val onSourceChosen: suspend (LibrarySource) -> Unit,
    /**
     * 出所を変える前に再生を止める（docs/adr/0070 決定5）。
     *
     * **`LogOutUseCase` は使わない。** 出所の切り替えはログアウトではなく、
     * トークンを捨てるのは行き過ぎ（オンラインへ戻るたびに入り直すことになる）。
     */
    private val stopPlayback: suspend () -> Unit,
    private val scope: CoroutineScope,
) : SessionEnder, SourceSwitcher {
    private val _uiState = MutableStateFlow<RootUiState>(RootUiState.Starting)
    val uiState: StateFlow<RootUiState> = _uiState.asStateFlow()

    init {
        scope.launch { decide() }
    }

    private suspend fun decide() {
        when (val source = readLibrarySource()) {
            null -> _uiState.value = RootUiState.ChoosingSource(error = null)
            is LibrarySource.Offline -> enterOffline(source)
            LibrarySource.Online -> enterOnline()
        }
    }

    /** 選択画面から呼ばれる。**保存してから入る。** */
    fun chooseSource(source: LibrarySource) {
        scope.launch {
            if (source is LibrarySource.Offline && !source.isConfigured) {
                _uiState.value = RootUiState.ChoosingSource(error = "音源の置き場を選んでください")
                return@launch
            }
            onSourceChosen(source)
            decide()
        }
    }

    /**
     * 設定の面から出所を変えたときに呼ぶ（docs/adr/0070 決定5）。
     *
     * **再生を止めてキューを捨ててから移る。** 別の入れ物の曲が
     * キューに残っていると、押した瞬間に開けない曲を引く。
     */
    override fun switchSource(source: LibrarySource) {
        scope.launch {
            _uiState.value = RootUiState.Starting
            stopPlayback()
            onSourceChosen(source)
            decide()
        }
    }

    private suspend fun enterOffline(source: LibrarySource.Offline) {
        if (!source.isConfigured) {
            _uiState.value = RootUiState.ChoosingSource(error = "音源の置き場が未設定です")
            return
        }
        // **ログインも同期も通らない**（docs/adr/0070 決定5）。
        syncThenShow()
    }

    private suspend fun enterOnline() {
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
     * 取り込んでから一覧を出す。
     *
     * **失敗しても一覧は出す。** 取得が落ちたときに画面ごと出さないのは過剰で、
     * 空の一覧と理由を見せる方が扱える。
     *
     * オフラインでは「取り込み」はフォルダを歩くこと（docs/adr/0070 決定9）。
     * 索引が効いていれば 1,946 曲でも実測 2.4 秒（SMB 越し）。
     */
    private suspend fun syncThenShow() {
        _uiState.value = RootUiState.Syncing
        val summary = library().sync()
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

    /**
     * 出所を選んでもらう（docs/adr/0070 決定5）。
     *
     * 初回と、オフラインの置き場が無くなったときに出る。
     */
    data class ChoosingSource(val error: String?) : RootUiState

    /** 保存済みトークンを確かめている。 */
    data object Restoring : RootUiState

    data class SignedOut(val error: AppError?) : RootUiState

    data object Syncing : RootUiState

    /** 一覧を出せる状態。取り込みが失敗していても出す。 */
    data class Ready(val syncError: AppError?, val syncedCount: Int) : RootUiState
}
