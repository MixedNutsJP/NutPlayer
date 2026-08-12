package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.auth.HandoffCode
import com.mixednuts.nutplayer.domain.auth.Session
import com.mixednuts.nutplayer.domain.auth.User
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * 会員認証。アカウントの発行と停止はサーバ側の責務のため、
 * 登録やパスワード再設定は持たない（docs/adr/0008）。
 */
interface AuthRepository {

    fun observeSession(): Flow<Session>

    /**
     * 保存済みトークンでサーバに問い合わせ、現在のセッションを確定する。起動時に呼ぶ。
     * トークンが無効なら [Session.Unauthenticated] を返し、保存済みトークンを破棄する。
     */
    suspend fun restoreSession(): AppResult<Session>

    suspend fun logIn(credentials: Credentials, deviceName: String): AppResult<User>

    /**
     * 招待リンクのワンタイムコードをセッションへ交換する（docs/adr/0021）。
     *
     * **再試行してはならない。** サーバは交換した時点でコードを無効化するため、
     * 2回目は必ず失敗する。成功後は [logIn] と区別のつかないセッションになる。
     */
    suspend fun exchangeHandoffCode(code: HandoffCode): AppResult<User>

    /** サーバへ revoke を送り、トークンを破棄する。通信に失敗しても端末側は必ず消す。 */
    suspend fun logOut(): AppResult<Unit>
}
