package com.mixednuts.nutplayer.data.remote.authenticator

import com.mixednuts.nutplayer.data.preference.SessionStore
import com.mixednuts.nutplayer.data.remote.api.AuthApi
import com.mixednuts.nutplayer.data.remote.dto.RefreshRequestDto
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 401 を受けたら1回だけリフレッシュして元のリクエストを再試行する。
 *
 * [authApi] を Provider で受けるのは、AuthApi が別の OkHttpClient に属していて
 * このクラスとの間に循環参照ができるため。
 *
 * OkHttp の Authenticator はワーカースレッドから同期的に呼ばれるので runBlocking で
 * 受けてよい。ここで suspend を跨ぐ手段がない。
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val sessionStore: SessionStore,
    private val authApi: Provider<AuthApi>,
    private val onSessionLost: SessionLostNotifier,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        // 再試行は1回まで。priorResponse を辿って無限ループを防ぐ。
        if (response.priorResponse != null) {
            return null
        }
        val refreshToken = sessionStore.readRefreshToken() ?: return null

        val refreshed = runCatching {
            runBlocking { authApi.get().refresh(RefreshRequestDto(refreshToken)) }
        }.getOrNull()

        if (refreshed == null) {
            sessionStore.clear()
            onSessionLost.notifySessionLost()
            return null
        }

        sessionStore.save(
            accessToken = refreshed.accessToken,
            refreshToken = refreshed.refreshToken,
            expiresAtEpochMs = System.currentTimeMillis() + refreshed.expiresInSeconds * MILLIS,
        )
        return response.request.newBuilder()
            .header("Authorization", "Bearer ${refreshed.accessToken}")
            .build()
    }

    private companion object {
        const val MILLIS = 1_000L
    }
}

/** セッション喪失を上位へ伝える口。UI はこれを受けてログイン画面へ戻る。 */
interface SessionLostNotifier {
    fun notifySessionLost()
}
