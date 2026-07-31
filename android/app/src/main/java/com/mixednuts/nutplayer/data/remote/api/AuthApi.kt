package com.mixednuts.nutplayer.data.remote.api

import com.mixednuts.nutplayer.data.remote.dto.LoginRequestDto
import com.mixednuts.nutplayer.data.remote.dto.LoginResponseDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshRequestDto
import com.mixednuts.nutplayer.data.remote.dto.RefreshResponseDto
import com.mixednuts.nutplayer.data.remote.dto.UserDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/**
 * 認証系。
 *
 * **認証を付けない OkHttpClient** で組み立てること。認証付きクライアントを使うと、
 * リフレッシュ要求自体が 401 を起こして TokenAuthenticator が無限再帰する
 * （docs/adr/0008）。
 */
interface AuthApi {

    @POST("api/v1/auth/login")
    suspend fun logIn(@Body request: LoginRequestDto): LoginResponseDto

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequestDto): RefreshResponseDto

    @POST("api/v1/auth/logout")
    suspend fun logOut(@Body request: RefreshRequestDto)

    /** 保存済みアクセストークンでの疎通確認。認証ヘッダは呼び出し側で付ける。 */
    @GET("api/v1/auth/me")
    suspend fun me(@retrofit2.http.Header("Authorization") authorization: String): UserDto
}
