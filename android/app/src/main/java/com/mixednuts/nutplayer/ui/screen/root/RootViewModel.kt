package com.mixednuts.nutplayer.ui.screen.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.deeplink.HandoffCodeReceiver
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ExchangeHandoffCodeUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveSessionUseCase
import com.mixednuts.nutplayer.domain.usecase.RestoreSessionUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

sealed interface RootUiState {
    data object Deciding : RootUiState
    data class Routed(val start: Destination) : RootUiState
}

/** 招待リンクからの引き継ぎの進行（docs/adr/0021）。 */
sealed interface HandoffStatus {
    data object Idle : HandoffStatus
    data object Exchanging : HandoffStatus
    data object Succeeded : HandoffStatus
    data class Failed(val error: AppError) : HandoffStatus
}

/**
 * 起動時の入口振り分け。
 *
 * セッション判定をここに集約し、**各画面では行わない**。
 * 判定が分散すると「ログイン前なのにライブラリが見える」経路が生まれる。
 *
 * 招待リンクからの引き継ぎもここで扱う。リンクは**どの画面を開いていても届く**ので、
 * ログイン画面に置くと「ログイン画面にいるときだけ動く」ものになってしまう。
 */
@HiltViewModel
class RootViewModel @Inject constructor(
    private val restoreSession: RestoreSessionUseCase,
    private val settingsRepository: SettingsRepository,
    private val exchangeHandoffCode: ExchangeHandoffCodeUseCase,
    handoffCodeReceiver: HandoffCodeReceiver,
    observeSession: ObserveSessionUseCase,
) : ViewModel() {

    private val uiState = MutableStateFlow<RootUiState>(RootUiState.Deciding)
    val state: StateFlow<RootUiState> = uiState.asStateFlow()

    private val handoffState = MutableStateFlow<HandoffStatus>(HandoffStatus.Idle)
    val handoff: StateFlow<HandoffStatus> = handoffState.asStateFlow()

    /** セッション喪失（リフレッシュ失敗）を UI が拾ってログイン画面へ戻すために公開する。 */
    val session: StateFlow<Session> = observeSession()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Session.Unauthenticated)

    /**
     * 起動の振り分けと引き継ぎを直列化する。
     *
     * これが無いと「交換成功 → ライブラリへ遷移 → 直後に [decide] が
     * トークン無しと判断して Login を確定 → グラフが組み直され、バックスタックごと
     * 巻き戻る」競合が起きる。直列化すれば [decide] は交換後の [session] を見る。
     */
    private val routing = Mutex()

    init {
        viewModelScope.launch { routing.withLock { decide() } }
        viewModelScope.launch {
            handoffCodeReceiver.codes.collect { code ->
                routing.withLock { exchange(code) }
            }
        }
    }

    /** ダイアログを閉じたときに呼ぶ。閉じた結果を再表示しないため。 */
    fun onHandoffHandled() {
        handoffState.value = HandoffStatus.Idle
    }

    /**
     * **再試行しない。** コードは1回限りで、2回目は必ず 401 になる（docs/adr/0021）。
     * 失敗したときは招待ページを開き直してもらうしかない。
     */
    private suspend fun exchange(code: HandoffCode) {
        handoffState.value = HandoffStatus.Exchanging
        when (val result = exchangeHandoffCode(code)) {
            is AppResult.Success -> {
                // 起動直後に届いた場合、decide がまだ Login を指していることがある。
                uiState.value = RootUiState.Routed(Destination.Library)
                handoffState.value = HandoffStatus.Succeeded
            }
            is AppResult.Failure -> {
                handoffState.value = HandoffStatus.Failed(result.error)
            }
        }
    }

    private suspend fun decide() {
        if (!settingsRepository.observeSettings().first().isServerConfigured) {
            uiState.value = RootUiState.Routed(Destination.ServerSetup)
            return
        }

        restoreSession()

        // 復元の成否ではなく、終わった後の状態で決める。
        // 通信不能でもトークンが残っていればライブラリへ入れる（キャッシュを見せる）。
        val hasStoredToken = settingsRepository.observeSettings().first().hasAuthToken
        uiState.value = when {
            session.value is Session.Authenticated -> RootUiState.Routed(Destination.Library)
            hasStoredToken -> RootUiState.Routed(Destination.Library)
            else -> RootUiState.Routed(Destination.Login)
        }
    }
}
