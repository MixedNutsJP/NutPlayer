package com.mixednuts.nutplayer.data.repository

import com.mixednuts.nutplayer.di.ForUpdate
import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.update.GitHubAppUpdateRepository
import com.mixednuts.nutplayer.update.GitHubReleaseApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 更新を GitHub Releases から取る（docs/adr/0075 決定5）。
 *
 * **中身は `shared` の [GitHubAppUpdateRepository]。**
 * ここは Hilt のための薄い包みで、Windows 版は同じものを直に組み立てている
 * （`AppComponent`）。**判定の規則を2つ持たない。**
 */
@Singleton
class AndroidAppUpdateRepository @Inject constructor(
    api: GitHubReleaseApi,
    @ForUpdate private val client: OkHttpClient,
) : AppUpdateRepository {

    private val delegate = GitHubAppUpdateRepository(
        api = api,
        platform = AppPlatform.ANDROID,
        fetchText = { url -> fetchText(url) },
    )

    override suspend fun fetchLatest(): AppResult<AppRelease?> = delegate.fetchLatest()

    /**
     * `SHA256SUMS` を読む（docs/adr/0075 決定8）。
     *
     * **取れなくても更新は進める。** 上げ忘れた版で誰も更新できなくなるより、
     * 照合を省くほうがまだよい（大きさの確認は残る）。
     */
    private suspend fun fetchText(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }
}
