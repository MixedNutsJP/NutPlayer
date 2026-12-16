package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.desktop.FakePlaybackController
import com.mixednuts.nutplayer.desktop.openfile.OneOffOpener
import java.util.concurrent.atomic.AtomicReference
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Permission
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.SessionStore
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.auth.UserId
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import com.mixednuts.nutplayer.fake.FakeLibraryRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

/**
 * 外から開かれた1曲が**どの画面へ行くか**（docs/adr/0080）。
 *
 * ## なぜ要るか
 *
 * ADR-0079 決定11 は「出所を選んでいなくても鳴る」で、
 * 目的は**「音楽を開いたのに設定を聞かれる」を起こさない**ことだった。
 *
 * Windows はそれが**効いていなかった** — 再生はするが画面を送っておらず、
 * 選択画面やログイン画面のまま鳴っていた。
 * **実装のとき「鳴るか」だけを確かめて「どの画面で鳴るか」を見ていなかった**ので、
 * ここで画面の行き先を縛る。
 *
 * **初回起動が一番大事。** 関連付けを入れた利用者が最初にダブルクリックしたときは
 * 出所が必ず未選択なので、守られていないと 100% 選択画面に当たる。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OneOffRoutingTest {

    private val opened = mutableListOf<Path>()
    private val started = mutableListOf<Unit>()
    private val stopped = mutableListOf<Unit>()

    /** 組み立てた presenter。**偽物が「鳴らす瞬間の画面」を覗くために要る。** */
    private val presenterRef = AtomicReference<RootPresenter?>(null)

    /** `start()` が呼ばれた瞬間の画面。**順序を縛るのはこれ**（docs/adr/0084 決定3）。 */
    private val stateWhenStarted = AtomicReference<RootUiState?>(null)

    /**
     * 整える／鳴らすを分けて受ける偽物（docs/adr/0084 決定3）。
     *
     * [prepares] を false にすると、**整わなかったときの行き先**を縛れる。
     */
    private inner class FakeOneOff(private val prepares: Boolean = true) : OneOffOpener {
        override suspend fun prepare(path: Path): Boolean {
            opened.add(path)
            return prepares
        }

        override fun start() {
            started.add(Unit)
            stateWhenStarted.set(presenterRef.get()?.uiState?.value)
        }
    }

    /**
     * 出所・接続先・セッションを決めて presenter を組む。
     *
     * 既定は**初回起動**（出所が未選択 → 選択画面）。
     */
    private fun TestScope.presenterWith(
        source: LibrarySource? = null,
        serverUrl: String = "",
        hasSession: Boolean = false,
        prepares: Boolean = true,
    ): RootPresenter {
        val auth = FakeAuth(
            restored = if (hasSession) Session.Authenticated(SOMEONE) else Session.Unauthenticated,
        )
        val library = FakeLibraryRepository()
        return RootPresenter(
            auth = auth,
            library = { library },
            // この試験では通らない（ログアウトは見ていない）。組み立てのために要るだけ。
            logOut = LogOutUseCase(auth, library, FakePlaybackController()),
            sessionStore = FakeSessionStore(hasSession),
            readServerUrl = { serverUrl },
            readLibrarySource = { source },
            onSourceChosen = {},
            stopPlayback = { stopped.add(Unit) },
            oneOff = FakeOneOff(prepares),
            scope = this,
        ).also(presenterRef::set)
    }

    // ---- 行き先（決定1・6） ----

    /** **初回起動。** 出所が未選択でも、選ばせずに鳴らす。 */
    @Test
    fun `選択画面で開かれたら単発の画面へ送る`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()
        assertTrue(presenter.uiState.value is RootUiState.ChoosingSource)

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        val state = presenter.uiState.value
        assertTrue("単発の画面へ行っていない: $state", state is RootUiState.PlayingOneOff)
        assertEquals(listOf(Path.of("D:/music/x.flac")), opened)
    }

    /** ログイン画面でも同じ。**ログインを待たせない。** */
    @Test
    fun `ログイン画面で開かれたら単発の画面へ送る`() = runTest {
        val presenter = presenterWith(source = LibrarySource.Online, serverUrl = "", hasSession = false)
        advanceUntilIdle()
        assertTrue(presenter.uiState.value is RootUiState.SignedOut)

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        assertTrue(presenter.uiState.value is RootUiState.PlayingOneOff)
    }

    /** **戻り先を覚える**（決定1）。推測で決めない。 */
    @Test
    fun `戻り先に元の画面を持つ`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()
        val before = presenter.uiState.value

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        val state = presenter.uiState.value as RootUiState.PlayingOneOff
        assertSame(before, state.returnTo)
    }

    /**
     * **一覧まで来ていたら画面を変えない**（決定6）。
     *
     * キューが差し替わって `PlayerBar` が映す（ADR-0079 決定2）。
     * 2026-12-11 に音が鳴るのを確認した経路なので、変えない。
     */
    @Test
    fun `一覧では画面を変えない`() = runTest {
        val presenter = presenterWith(
            source = LibrarySource.Online,
            serverUrl = "https://example.invalid",
            hasSession = true,
        )
        advanceUntilIdle()
        val ready = presenter.uiState.value
        assertTrue("前提が崩れている: $ready", ready is RootUiState.Ready)

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        assertSame("画面を変えてしまった", ready, presenter.uiState.value)
        assertEquals("鳴らしていない", 1, opened.size)
    }

    /** 単発中にもう1つ開いても、**戻り先は最初のものを保つ。** */
    @Test
    fun `単発中に開き直しても戻り先を入れ替えない`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()
        val origin = presenter.uiState.value

        presenter.playOpenedFile(Path.of("D:/music/first.flac"))
        advanceUntilIdle()
        presenter.playOpenedFile(Path.of("D:/music/second.flac"))
        advanceUntilIdle()

        val state = presenter.uiState.value as RootUiState.PlayingOneOff
        assertSame("戻り先が単発の画面になった", origin, state.returnTo)
        assertEquals(2, opened.size)
    }

    // ---- 戻る（決定7） ----

    @Test
    fun `やめたら元の画面へ戻る`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()
        val origin = presenter.uiState.value

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()
        presenter.leaveOneOff()
        advanceUntilIdle()

        assertSame(origin, presenter.uiState.value)
        assertEquals("再生を止めていない", 1, stopped.size)
    }

    /** 単発でないときに呼ばれても**何もしない。** */
    @Test
    fun `単発でなければ戻る操作は効かない`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()
        val before = presenter.uiState.value

        presenter.leaveOneOff()
        advanceUntilIdle()

        assertSame(before, presenter.uiState.value)
        assertEquals("止める必要が無いのに止めた", 0, stopped.size)
    }

    // ---- 直列化（決定4） ----

    /**
     * **振り分けの途中に届いても潰されない**（決定4）。
     *
     * ## 本当に重ねる
     *
     * ただ続けて呼ぶだけでは**試験にならない。** `decide()` が最後まで
     * 中断せずに走り切るので、鍵が無くても順番に実行されて通ってしまう。
     *
     * **`readServerUrl` を止めて、`decide()` を途中で中断させる。**
     * そこへ単発を差し込むと、鍵が無ければ
     *
     * 1. 単発が `PlayingOneOff` にする
     * 2. 止めていた `decide()` が再開して **`SignedOut` で上書きする**
     *
     * となり、**鳴っているのにログイン画面**（ADR-0080 の背景そのもの）になる。
     * 鍵があれば単発は `decide()` の完了を待つので、最後に `PlayingOneOff` が残る。
     */
    @Test
    fun `振り分けの途中に開かれても潰されない`() = runTest {
        val gate = CompletableDeferred<String>()
        val auth = FakeAuth(restored = Session.Unauthenticated)
        val library = FakeLibraryRepository()
        val presenter = RootPresenter(
            auth = auth,
            library = { library },
            logOut = LogOutUseCase(auth, library, FakePlaybackController()),
            sessionStore = FakeSessionStore(present = false),
            // **ここで止まる。** 起動直後の `decide()` が中断する。
            readServerUrl = { gate.await() },
            readLibrarySource = { LibrarySource.Online },
            onSourceChosen = {},
            stopPlayback = { stopped.add(Unit) },
            oneOff = FakeOneOff(),
            scope = this,
        )
        advanceUntilIdle()
        assertTrue("まだ振り分けの途中のはず", presenter.uiState.value is RootUiState.Starting)

        // 振り分けが止まっている最中に差し込む。
        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        // 振り分けを再開させる。
        gate.complete("")
        advanceUntilIdle()

        val state = presenter.uiState.value
        assertTrue("振り分けに潰された: $state", state is RootUiState.PlayingOneOff)
        assertTrue(
            "戻り先がログイン画面になっていない",
            (state as RootUiState.PlayingOneOff).returnTo is RootUiState.SignedOut,
        )
    }

    /** 初回起動（出所が未選択）でも、戻り先は選択画面になる。 */
    @Test
    fun `初回起動では戻り先が選択画面になる`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        val state = presenter.uiState.value as RootUiState.PlayingOneOff
        assertTrue(state.returnTo is RootUiState.ChoosingSource)
    }

    // ---- 偽物 ----

    /**
     * **復元だけを決める。** 他の口はこの試験で通らない。
     *
     * `FakeAuthRepository`（`shared`）は復元を未認証から始めるので、
     * 「トークンがあって一覧まで行く」筋を作れない。
     */
    private class FakeAuth(private val restored: Session) : AuthRepository {
        override fun observeSession(): Flow<Session> = MutableStateFlow(restored)
        override suspend fun restoreSession(): AppResult<Session> = AppResult.Success(restored)
        override suspend fun logIn(credentials: Credentials, deviceName: String) =
            error("この試験では通らない")

        override suspend fun exchangeHandoffCode(code: HandoffCode) = error("この試験では通らない")
        override suspend fun logOut(): AppResult<Unit> = AppResult.Success(Unit)
    }

    private companion object {
        /** 復元が通ったときの会員。中身は見ないので最小限。 */
        val SOMEONE = User(
            id = UserId(1),
            username = "someone",
            displayName = "だれか",
            permissions = setOf(Permission.MUSIC_READ),
        )
    }

    private class FakeSessionStore(private val present: Boolean) : SessionStore {
        override fun readAccessToken(): String? = if (present) "token" else null
        override fun readRefreshToken(): String? = if (present) "refresh" else null
        override fun save(accessToken: String, refreshToken: String, expiresAtEpochMs: Long) = Unit
        override fun isAccessTokenExpired(nowEpochMs: Long): Boolean = false
        override fun hasSession(): Boolean = present
        override fun clear() = Unit
    }

    // ---- 整える → 画面を送る → 鳴らす（docs/adr/0084 決定3） ----------------

    /**
     * **鳴り始めた時点で、画面はもう単発の面になっている。**
     *
     * 逆だった頃は「起動しています…」や選択画面のまま音が出ていた（ADR-0084 背景）。
     */
    @Test
    fun `鳴らすのは画面を送った後`() = runTest {
        val presenter = presenterWith(source = null)
        advanceUntilIdle()

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        assertEquals(listOf(Unit), started)
        assertTrue(
            "鳴り始めた時点の画面が単発の面でない: ${stateWhenStarted.get()}",
            stateWhenStarted.get() is RootUiState.PlayingOneOff,
        )
    }

    /** 一覧まで来ているときは画面を変えない（ADR-0080 決定6）。**鳴るのは変わらない。** */
    @Test
    fun `一覧では画面を変えずに鳴らす`() = runTest {
        val presenter = presenterWith(
            source = LibrarySource.Online,
            serverUrl = "https://example.invalid",
            hasSession = true,
        )
        advanceUntilIdle()
        assertTrue("前提が崩れている: ${presenter.uiState.value}", presenter.uiState.value is RootUiState.Ready)

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        assertEquals(listOf(Unit), started)
        assertTrue(stateWhenStarted.get() is RootUiState.Ready)
    }

    /** **整わなければ鳴らさない。** */
    @Test
    fun `整わなければ鳴らさない`() = runTest {
        val presenter = presenterWith(source = null, prepares = false)
        advanceUntilIdle()

        presenter.playOpenedFile(Path.of("D:/music/x.flac"))
        advanceUntilIdle()

        assertEquals(emptyList<Unit>(), started)
    }

    /**
     * **整わなくても画面は送る**（ADR-0080 決定5）。
     *
     * 鳴らせなかった理由を `Ready` 以外で描いているのは `OneOffScreen` だけ。
     * 送らないと、選択画面やログイン画面から開いたときに**無言になる。**
     */
    @Test
    fun `整わなくても単発の画面へ送る`() = runTest {
        val presenter = presenterWith(source = null, prepares = false)
        advanceUntilIdle()

        presenter.playOpenedFile(Path.of("D:/music/壊れた.xyz"))
        advanceUntilIdle()

        val state = presenter.uiState.value
        assertTrue("理由を描ける画面へ行っていない: $state", state is RootUiState.PlayingOneOff)
    }
}
