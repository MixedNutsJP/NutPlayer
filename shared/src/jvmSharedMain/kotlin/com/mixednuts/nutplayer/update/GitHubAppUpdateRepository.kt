package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppResult

/**
 * 更新を GitHub Releases から取る（docs/adr/0075 決定5・9）。
 *
 * **[AppUpdateRepository] の口は変えていない。**
 * `fetchLatest(): AppResult<AppRelease?>` のまま中身だけ差し替えたので、
 * 画面も `UpdatePresenter` もそのまま動く。
 *
 * ## 届かない理由は**すべて「更新なし」に畳む**（決定9）
 *
 * | | |
 * |---|---|
 * | 404 | リリースがまだ無い |
 * | 401 / 403 | **リポジトリが private のまま、またはレート制限**（無認証 60回/時） |
 * | 通信できない | 圏外・遮断 |
 * | タグが読めない / 資産が無い | 配布物とタグが揃っていない |
 *
 * **どれも利用者には何もできない。** 赤字を出さず、黙って「更新なし」にする。
 * 以前は 404 だけを畳んでいたため、**接続先を持たないオフラインの利用者に
 * 「更新を確認できません」と赤字が出ていた**（決定9 の背景4）。
 *
 * ## 認証付きクライアントを渡してはいけない
 *
 * [api] と [fetchText] には**素のクライアント**を差すこと。
 * `AuthInterceptor` が載っていると NutStream のトークンが GitHub へ飛び、
 * `ServerUrlInterceptor` が載っていると宛先が利用者のサーバへ書き換わる（決定6）。
 */
class GitHubAppUpdateRepository(
    private val api: GitHubReleaseApi,
    /** このアプリがどちらの配布物を欲しいか。 */
    private val platform: AppPlatform,
    /**
     * `SHA256SUMS` を読む（docs/adr/0075 決定8）。
     *
     * **取れなくても更新は進める。** 照合値が無いだけで、
     * リリースそのものは正常にありうる。`null` を返せば照合しない。
     */
    private val fetchText: suspend (url: String) -> String?,
    private val repository: String = UpdateSource.REPOSITORY,
) : AppUpdateRepository {

    override suspend fun fetchLatest(): AppResult<AppRelease?> {
        val (owner, repo) = split(repository) ?: return AppResult.Success(null)

        val dto = runCatching { api.latestRelease(owner, repo) }.getOrNull()
            ?: return AppResult.Success(null)

        /*
         * 照合値は**取れたら使う。** ここで失敗しても更新は止めない。
         * 止めると、SHA256SUMS を上げ忘れた版で誰も更新できなくなる。
         */
        val checksums = ReleaseAssets.checksumUrlOf(dto)?.let { url ->
            runCatching { fetchText(url) }.getOrNull()
        }

        return AppResult.Success(ReleaseAssets.toRelease(dto, platform, checksums))
    }

    /** `owner/repo` を分ける。**形が違えば null**（更新なしに畳む）。 */
    private fun split(value: String): Pair<String, String>? {
        val parts = value.split("/")
        if (parts.size != 2) return null
        if (parts.any { it.isBlank() }) return null
        return parts[0] to parts[1]
    }
}
