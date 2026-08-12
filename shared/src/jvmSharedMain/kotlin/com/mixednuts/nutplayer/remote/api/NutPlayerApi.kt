package com.mixednuts.nutplayer.remote.api

import com.mixednuts.nutplayer.remote.dto.AppReleaseDto
import com.mixednuts.nutplayer.remote.dto.SyncResponseDto
import com.mixednuts.nutplayer.remote.dto.TrackDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** ライブラリ系。認証付きの OkHttpClient で組み立てる。 */
interface NutPlayerApi {

    /**
     * 差分同期。[since] を省略すると全件。
     * クライアントが常用するのはこの1本で、アルバムとアーティストは端末側で導出する。
     */
    @GET("api/v1/sync")
    suspend fun sync(
        @Query("since") since: String?,
        @Query("limit") limit: Int,
    ): SyncResponseDto

    @GET("api/v1/tracks/{id}")
    suspend fun getTrack(@Path("id") id: Long): TrackDto

    /**
     * 公開中のアプリの版。**未公開なら 404**（docs/adr/0031）。
     *
     * [platform] は [com.mixednuts.nutplayer.domain.model.AppPlatform] の `wire`。
     * **Android と Windows は別物として配る**ので、どちらが欲しいかを名乗る
     * （docs/adr/0054）。省くとサーバは android として扱う。
     */
    @GET("api/v1/app/latest")
    suspend fun latestAppRelease(@Query("platform") platform: String): AppReleaseDto
}
