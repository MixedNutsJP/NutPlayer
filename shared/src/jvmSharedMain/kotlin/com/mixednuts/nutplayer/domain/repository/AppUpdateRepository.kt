package com.mixednuts.nutplayer.domain.repository

import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.result.AppResult

interface AppUpdateRepository {

    /**
     * 公開中の版を取る。**未公開なら `null` を返す**（失敗ではない）。
     *
     * サーバは未公開時に 404 を返すが、それは「まだ何も置いていない」という
     * 正常な状態であって、利用者に見せるべき失敗ではない。
     */
    suspend fun fetchLatest(): AppResult<AppRelease?>
}
