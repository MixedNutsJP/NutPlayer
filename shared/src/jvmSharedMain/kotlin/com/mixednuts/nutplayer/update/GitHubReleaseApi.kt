package com.mixednuts.nutplayer.update

import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path

/**
 * GitHub Releases の読み取り（docs/adr/0075 決定5）。
 *
 * **認証を付けない。** 公開リポジトリなら要らず、private では
 * トークンが要るが**公開するアプリにトークンは埋め込めない**（決定5）。
 *
 * 宛先は [UpdateSource.API_BASE_URL] に固定する。
 * **`ServerUrlInterceptor` を挟んだクライアントで使わないこと** —
 * 利用者のサーバへ書き換えられる（決定6）。
 */
interface GitHubReleaseApi {

    /**
     * 最新の公開リリース。
     *
     * `releases/latest` は**下書きと事前公開を除いたもの**を返すが、
     * それでも [GitHubReleaseDto.draft] と [GitHubReleaseDto.prerelease] を見る。
     * API の既定に寄りかからない。
     *
     * 無ければ 404。private のままなら 404 か 401。**どちらも「更新なし」。**
     */
    @Headers("Accept: application/vnd.github+json", "X-GitHub-Api-Version: 2022-11-28")
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun latestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
    ): GitHubReleaseDto
}
