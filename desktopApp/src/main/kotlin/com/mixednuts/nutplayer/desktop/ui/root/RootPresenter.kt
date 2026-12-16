package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.openfile.OneOffOpener
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.file.Path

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
    /**
     * 外から開かれた1曲を整えて鳴らす（docs/adr/0080 決定3・docs/adr/0084 決定3）。
     *
     * **`Main.kt` から直に `OpenFilePlayer` を叩かせない。**
     * 画面の状態を持っているのはここなので、叩かれると
     * 「鳴っているのにログイン画面のまま」になる（ADR-0080 背景）。
     *
     * **整えると鳴らすが割れている。** 画面を先に出してから鳴らすため。
     */
    private val oneOff: OneOffOpener,
    private val scope: CoroutineScope,
) : SessionEnder, SourceSwitcher {
    private val _uiState = MutableStateFlow<RootUiState>(RootUiState.Starting)
    val uiState: StateFlow<RootUiState> = _uiState.asStateFlow()

    /**
     * 画面を決める処理を**1つずつ**通す（docs/adr/0080 決定4）。
     *
     * 起動直後は [decide] が走っている最中に、引数で渡された1曲が届く。
     * 守らないと**鳴らし始めてから選択画面へ飛ばされる。**
     * Android 側も同じ鍵で守っている（`RootViewModel` の `routing`）。
     *
     * **再入しない。** [decide] 自身は鍵を取らず、呼ぶ側が取る。
     */
    private val routing = Mutex()

    init {
        scope.launch { routing.withLock { decide() } }
    }

    /**
     * 外から開かれた1曲を鳴らし、単発の画面へ送る（docs/adr/0080 決定1・6）。
     *
     * **出所の選択もログインも待たない**（docs/adr/0079 決定11）。
     *
     * | いまの画面 | どうするか |
     * |---|---|
     * | 一覧（[RootUiState.Ready]） | **変えない。** キューが差し替わり `PlayerBar` が映す（決定6） |
     * | 単発（[RootUiState.PlayingOneOff]） | 曲だけ入れ替える。**戻り先は最初のものを保つ** |
     * | それ以外 | 単発の画面へ送り、**いまの画面を戻り先にする** |
     *
     * 鳴らせなくても画面は送る。**理由はその画面で出す**（決定5）。
     * 送らないと、選択画面やログイン画面から開いたときに無言で何も起きない。
     */
    fun playOpenedFile(path: Path) {
        scope.launch {
            routing.withLock {
                /*
                 * **整える → 画面を送る → 鳴らす**（docs/adr/0084 決定3）。
                 * 順序を入れ替えると「起動しています…」のまま音が出る。
                 */
                val prepared = oneOff.prepare(path)

                /*
                 * **整わなくても画面は送る**（docs/adr/0080 決定5）。
                 * 鳴らせなかった理由を `Ready` 以外で描いているのは `OneOffScreen` だけ。
                 * 送らないと、選択画面やログイン画面から開いたときに**無言になる。**
                 */
                _uiState.value = when (val current = _uiState.value) {
                    is RootUiState.Ready -> current
                    is RootUiState.PlayingOneOff -> current
                    else -> RootUiState.PlayingOneOff(returnTo = current)
                }

                /*
                 * **順序を記録に残す**（docs/adr/0084 決定3）。
                 *
                 * 画面がいつ切り替わったかは外から測れない（窓のハンドルは
                 * 器が出来た時刻で、絵が出た時刻ではない）。**調査用の組で
                 * 前後が読めるようにしておかないと、直ったことを確かめられない。**
                 */
                Log.debug("OPEN [画面=${_uiState.value::class.simpleName}, 整った=$prepared]")
                if (prepared) {
                    oneOff.start()
                    Log.debug("OPEN [鳴らし始めた]")
                }
            }
        }
    }

    /**
     * 単発をやめて元の画面へ戻る（docs/adr/0080 決定1・7）。
     *
     * **袋小路にしない。** 音楽ファイルから入った利用者が、
     * そのままアプリを使い始められるようにする。
     *
     * 戻り先が [RootUiState.ChoosingSource] なら選択画面、
     * [RootUiState.SignedOut] ならログイン画面へ返る。
     */
    fun leaveOneOff() {
        scope.launch {
            routing.withLock {
                val current = _uiState.value
                if (current !is RootUiState.PlayingOneOff) return@withLock
                stopPlayback()
                _uiState.value = current.returnTo
            }
        }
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
            routing.withLock {
                if (source is LibrarySource.Offline && !source.isConfigured) {
                    _uiState.value = RootUiState.ChoosingSource(error = "音源の置き場を選んでください")
                    return@withLock
                }
                onSourceChosen(source)
                decide()
            }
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
            routing.withLock {
                _uiState.value = RootUiState.Starting
                stopPlayback()
                onSourceChosen(source)
                decide()
            }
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
        scope.launch { routing.withLock { syncThenShow() } }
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
        routing.withLock {
            logOut()
            betweenLogOutAndLogin()
            _uiState.value = RootUiState.SignedOut(error = null)
        }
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

    /**
     * 外から開かれた1曲だけを鳴らしている（docs/adr/0080 決定1）。
     *
     * **ライブラリもセッションも要らない。** 出所を選ぶ前でも入れる
     * （docs/adr/0079 決定11。「音楽を開いたのに設定を聞かれる」を起こさない）。
     *
     * @param returnTo 単発をやめたときに戻る画面。**推測で決めない**ため持ち回る。
     *   選択画面から来たのかログイン画面から来たのかは、ここにしか残らない。
     */
    data class PlayingOneOff(val returnTo: RootUiState) : RootUiState
}
