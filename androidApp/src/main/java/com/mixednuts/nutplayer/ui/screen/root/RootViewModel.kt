package com.mixednuts.nutplayer.ui.screen.root

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.deeplink.HandoffLink
import com.mixednuts.nutplayer.deeplink.HandoffLinkReceiver
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.library.LibrarySourceGateway
import com.mixednuts.nutplayer.openfile.OpenFilePlayback
import com.mixednuts.nutplayer.openfile.OpenFileReceiver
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

sealed interface RootUiState {
    data object Deciding : RootUiState
    data class Routed(val start: Destination) : RootUiState
}

/** 招待リンクからの引き継ぎの進行（docs/adr/0021、0028）。 */
sealed interface HandoffStatus {
    data object Idle : HandoffStatus

    /**
     * 接続先の確認待ち（docs/adr/0028）。
     *
     * **リンクが名乗ったホストを見せてから採用する。** 黙って採用すると、
     * 細工したリンクで気づかないうちに別のサーバへ向けられる。
     */
    data class ConfirmingServer(val host: String) : HandoffStatus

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
    /**
     * ライブラリの出所（docs/adr/0076 決定7）。
     *
     * **保存・許可・差し替えを1つの口にまとめてある。**
     * ここで順番を間違えると「選んだのに読めない」状態になるため。
     */
    private val librarySources: LibrarySourceGateway,
    private val exchangeHandoffCode: ExchangeHandoffCodeUseCase,
    /** 外から開かれた1曲（docs/adr/0079 決定6・11）。 */
    private val openFilePlayer: OpenFilePlayback,
    handoffLinkReceiver: HandoffLinkReceiver,
    openFileReceiver: OpenFileReceiver,
    observeSession: ObserveSessionUseCase,
) : ViewModel() {

    private val uiState = MutableStateFlow<RootUiState>(RootUiState.Deciding)
    val state: StateFlow<RootUiState> = uiState.asStateFlow()

    private val handoffState = MutableStateFlow<HandoffStatus>(HandoffStatus.Idle)
    val handoff: StateFlow<HandoffStatus> = handoffState.asStateFlow()

    /**
     * 前に選んだフォルダ（docs/adr/0076 決定7）。
     *
     * **選び直さずに済ませられるように出す。** 出所をオンラインへ変えて
     * 戻ってきた人に、同じフォルダを探させない。
     */
    val savedOfflineRoot: StateFlow<String> = librarySources.observe()
        .map { (it as? LibrarySource.Offline)?.root.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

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

    /**
     * 確認待ちのリンク。**確認は利用者の操作を待つので、待つ間はロックを持たない。**
     * 持ったままだと起動の振り分けが止まり、背後の画面が出ないまま固まる。
     */
    private val pendingLink = MutableStateFlow<HandoffLink?>(null)

    init {
        viewModelScope.launch { routing.withLock { decide() } }
        viewModelScope.launch {
            handoffLinkReceiver.links.collect { link ->
                routing.withLock { begin(link) }
            }
        }
        /*
         * 外から開かれた音源（docs/adr/0079 決定6・11）。
         *
         * **振り分けと直列化する。** 起動直後に届くと `decide()` と競合し、
         * 「鳴らし始めてから選択画面へ飛ばされる」ことになる。
         */
        viewModelScope.launch {
            openFileReceiver.requests.collect { uri ->
                routing.withLock { playOpenedFile(uri) }
            }
        }
    }

    /**
     * 外から開かれた1曲を鳴らし、再生画面へ送る（docs/adr/0079 決定2・11）。
     *
     * **出所の選択を待たない。** まだ選んでいなくても鳴らす
     * （「音楽を開いたのに設定を聞かれる」を起こさない）。
     *
     * **キューは差し替わる**（決定2）。聞いていたものは失われる。
     */
    private suspend fun playOpenedFile(uriString: String) {
        openFilePlayer.open(uriString)
        uiState.value = RootUiState.Routed(Destination.Player())
    }

    /**
     * 出所を選んだ（docs/adr/0076 決定7）。
     *
     * **オフラインは読み取りの許可を永続化する。** `takePersistableUriPermission`
     * を呼ばないと、次に起動したときに同じフォルダを読めない。
     */
    fun onSourceChosen(source: LibrarySource) {
        viewModelScope.launch {
            routing.withLock {
                librarySources.choose(source)
                decide()
            }
        }
    }

    /** ダイアログを閉じたときに呼ぶ。閉じた結果を再表示しないため。 */
    fun onHandoffHandled() {
        handoffState.value = HandoffStatus.Idle
    }

    /** 接続先の確認で「接続する」を選んだとき。 */
    fun onServerConfirmed() {
        val link = pendingLink.value ?: return
        pendingLink.value = null
        viewModelScope.launch {
            routing.withLock {
                // 交換より先に保存する。宛先が決まっていないと交換要求が飛ばない。
                link.server?.let { settingsRepository.updateServerBaseUrl(it.value) }
                exchange(link.code)
            }
        }
    }

    /** 接続先の確認で「やめる」を選んだとき。**接続先は保存しない。** */
    fun onServerRejected() {
        pendingLink.value = null
        handoffState.value = HandoffStatus.Idle
    }

    /**
     * 接続先を採用してよいかを決めてから交換へ進む（docs/adr/0028）。
     *
     * **採用するのは接続先が未設定のときだけ。** 既に設定済みの端末を
     * リンク1つで別のサーバへ向け替えられないようにする。
     * 設定済みなら `server` を無視して、これまでどおり交換だけを行う。
     */
    private suspend fun begin(link: HandoffLink) {
        val server = link.server
        val configured = settingsRepository.observeSettings().first().isServerConfigured
        if (server == null || configured) {
            exchange(link.code)
            return
        }
        pendingLink.value = link
        handoffState.value = HandoffStatus.ConfirmingServer(server.host)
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
        /*
         * **出所を先に決める**（docs/adr/0076 決定7）。
         *
         * まだ選んでいなければ選択画面へ。既定でどちらにも寄せないので、
         * **サーバを持たない人がログイン画面で詰まらない**（docs/adr/0070 決定5）。
         */
        /*
         * **単発を抱えているなら、出所を聞かずに再生画面へ**（docs/adr/0079 決定11）。
         *
         * 起動と同時に外から開かれた場合、ここが選択画面へ送ってしまうと
         * 鳴り始めた音の上に設定の画面が出る。
         */
        if (openFilePlayer.hasOpened()) {
            uiState.value = RootUiState.Routed(Destination.Player())
            return
        }

        val source = librarySources.read()
        if (source == null) {
            uiState.value = RootUiState.Routed(Destination.SourceChooser)
            return
        }

        /*
         * **オフラインならログインを求めない。** 繋ぐ先が無いので
         * セッションの復元も接続先の確認も意味が無い。
         */
        if (source is LibrarySource.Offline) {
            librarySources.apply(source)
            uiState.value = RootUiState.Routed(
                if (source.isConfigured) Destination.Library else Destination.SourceChooser,
            )
            return
        }

        librarySources.apply(source)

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
