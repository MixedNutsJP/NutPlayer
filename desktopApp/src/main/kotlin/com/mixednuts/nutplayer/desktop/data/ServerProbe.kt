package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.mapper.UserDtoMapper
import com.mixednuts.nutplayer.remote.runCatchingApi
import com.mixednuts.nutplayer.repository.AuthRepositoryImpl
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * 実サーバとの疎通確認（docs/adr/0041）。**アプリの機能ではなく検証用の入口。**
 *
 * ```
 * # 環境変数で渡す（推奨）
 * $env:NUTPLAYER_USER = "…"; $env:NUTPLAYER_PASSWORD = "…"
 * ./gradlew :desktopApp:probeServer -Pserver=https://…
 *
 * # 二度目以降は保存済みトークンで済む
 * ./gradlew :desktopApp:probeServer
 * ```
 *
 * **パスワードをコマンドライン引数で渡さない。** シェルの履歴に残り、
 * 実行中は他のプロセスからコマンドラインとして読める。
 * bash では `!` が履歴展開に食われて `event not found` にもなる。
 * `-Ppassword=` も一応受けるが、環境変数を先に見る。
 *
 * 通るのは **`shared` の `remote/` そのまま**で、desktop 側は OkHttp と Retrofit を
 * 組んでいるだけ。ここが通れば通信層の共有（docs/adr/0038）が成立していることになる。
 */
object ServerProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        runBlocking { probe(args) }
    }

    private suspend fun probe(args: Array<String>) {
        val settings = DesktopSettingsStore()
        args.getOrNull(0)?.takeIf { it.isNotBlank() }?.let(settings::setServerBaseUrl)

        val server = settings.readServerBaseUrl()
        if (server.isBlank()) {
            error("接続先が未設定。-Pserver=https://… を渡すこと（docs/adr/0022 により焼き込まない）")
        }
        println("接続先: $server")
        println("保存先: ${DesktopStorage.directory}")

        val sessionStore = DesktopSessionStore()
        val lost = object : SessionLostNotifier {
            override fun notifySessionLost() = println("  !! セッションが失われた（リフレッシュ失敗）")
        }
        val verbose = System.getenv(VERBOSE_ENV) != null
        val network = DesktopNetwork(settings, sessionStore, lost, verbose = verbose)

        val auth: AuthRepository = AuthRepositoryImpl(
            authApi = network.authApi,
            sessionStore = sessionStore,
            userMapper = UserDtoMapper(),
            errorMapper = network.errorMapper,
        )

        // **環境変数を優先する。** 引数より安全な渡し方を既定にしておく。
        val user = System.getenv(USER_ENV)?.takeIf { it.isNotBlank() }
            ?: args.getOrNull(1)?.takeIf { it.isNotBlank() }
        val password = System.getenv(PASSWORD_ENV)?.takeIf { it.isNotBlank() }
            ?: args.getOrNull(2)?.takeIf { it.isNotBlank() }

        if (!user.isNullOrBlank() && !password.isNullOrBlank()) {
            println("--- ログイン ---")
            val credentials = Credentials(username = user, password = password)
            when (val result = auth.logIn(credentials, deviceName = DEVICE_NAME)) {
                is AppResult.Success -> println("  成功: ${result.value.username}")
                is AppResult.Failure -> {
                    println("  失敗: ${result.error}")
                    return
                }
            }
        } else {
            println("--- 保存済みセッションで続行（資格情報の指定なし） ---")
            if (!sessionStore.hasSession()) {
                error(
                    "保存済みのセッションが無い。$USER_ENV と $PASSWORD_ENV を設定するか、" +
                        "-Puser / -Ppassword を渡すこと",
                )
            }
        }

        println("--- セッションの復元（GET /auth/me） ---")
        when (val restored = auth.restoreSession()) {
            is AppResult.Success -> println("  ${describe(restored.value)}")
            is AppResult.Failure -> println("  失敗: ${restored.error}")
        }

        println("--- ライブラリの同期（GET /api/v1/sync） ---")
        syncAll(network)

        println("--- 会員の状態を購読で確認 ---")
        println("  ${describe(auth.observeSession().first())}")
    }

    /**
     * 全件を取り切る。**ページ送りは Android 版と同じ形**（`since=next_since` で進める）。
     * `offset` で送るとページング中の更新で取りこぼす（docs/04-api-design.md）。
     */
    private suspend fun syncAll(network: DesktopNetwork) {
        tailrec suspend fun fetch(
            since: String?,
            page: Int,
            total: Int,
            hires: Int,
        ) {
            if (page > MAX_PAGES) {
                println("  !! ページ数が $MAX_PAGES を超えた。打ち切る")
                return
            }

            val startedAt = System.nanoTime()
            val result = network.errorMapper.runCatchingApi {
                network.api.sync(since = since, limit = PAGE_SIZE)
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            when (result) {
                is AppResult.Failure -> {
                    println("  失敗（$page ページ目 / ${elapsedMs}ms）: ${result.error}")
                    println("  ※ 403 / 429 / 503 が HTML で返るときは Cloudflare の Bot 対策を疑う（CLAUDE.md）")
                    return
                }

                is AppResult.Success -> {
                    val response = result.value
                    val pageHires = response.tracks.count {
                        (it.bitDepth ?: 16) >= 24 || it.sampleRateHz > 48_000
                    }
                    println(
                        "  $page ページ目: ${response.tracks.size} 件 / ${elapsedMs}ms" +
                            " / 削除 ${response.deletedIds.size} 件 / 続き ${response.hasMore}",
                    )
                    if (page == 1) {
                        response.tracks.take(SAMPLE_COUNT).forEach {
                            println(
                                "      ${it.id}  ${it.title} / ${it.albumArtist} / ${it.album}" +
                                    "  ${it.sampleRateHz}Hz ${it.bitDepth ?: "-"}bit ${it.codec}",
                            )
                        }
                    }

                    val nextTotal = total + response.tracks.size
                    val nextHires = hires + pageHires

                    if (!response.hasMore) {
                        println("  合計 $nextTotal 件（うちハイレゾ $nextHires 件）")
                        println("  サーバ時刻: ${response.serverTime}")
                        return
                    }
                    fetch(response.nextSince, page + 1, nextTotal, nextHires)
                }
            }
        }

        fetch(since = null, page = 1, total = 0, hires = 0)
    }

    private fun describe(session: Session): String = when (session) {
        Session.Unauthenticated -> "未ログイン"
        is Session.Authenticated -> "会員: ${session.user.username}"
    }

    /** `NUTPLAYER_VERBOSE` を設定すると OkHttp のログを出す。既定は静かにする。 */
    private const val VERBOSE_ENV = "NUTPLAYER_VERBOSE"

    private const val USER_ENV = "NUTPLAYER_USER"
    private const val PASSWORD_ENV = "NUTPLAYER_PASSWORD"

    /** サーバの会員画面に出る名前。何から繋いだかが分かるようにする。 */
    private const val DEVICE_NAME = "NutPlayer for Windows (probe)"

    /**
     * 1ページの件数。**Android 版と揃える**（`LibraryRepositoryImpl.PAGE_SIZE`）。
     *
     * 契約（docs/04-api-design.md）に上限の記載は無いが、**2000 を渡すと 400 が返る**
     * ことを実測した（2026-08-12）。既定値の 1000 を超えないようにする。
     */
    private const val PAGE_SIZE = 1_000

    /** 暴走よけ。1,943 曲なら 2 ページで終わる。 */
    private const val MAX_PAGES = 50

    private const val SAMPLE_COUNT = 5
}
