package com.mixednuts.nutplayer.data.remote.api

import com.mixednuts.nutplayer.data.remote.dto.AppReleaseDto
import com.mixednuts.nutplayer.data.remote.dto.SyncResponseDto
import com.mixednuts.nutplayer.data.remote.dto.TrackDto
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

    /** 公開中のアプリの版。**未公開なら 404**（docs/adr/0031）。 */
    @GET("api/v1/app/latest")
    suspend fun latestAppRelease(): AppReleaseDto
}
