package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * 届かない理由を**すべて「更新なし」に畳む**（docs/adr/0075 決定9）。
 *
 * ここが背景4 の不具合の修正点。以前は 404 だけを畳んでいたため、
 * **接続先を持たないオフラインの利用者に赤字が出ていた。**
 */
class GitHubAppUpdateRepositoryTest {

    private fun release(tag: String = "v1.7.2") = GitHubReleaseDto(
        tagName = tag,
        assets = listOf(
            GitHubAssetDto(
                name = "NutPlayer_v1.7.2_setup.exe",
                browserDownloadUrl = "https://example.invalid/NutPlayer_v1.7.2_setup.exe",
                size = 51_000_000L,
            ),
            GitHubAssetDto(
                name = UpdateSource.CHECKSUM_ASSET_NAME,
                browserDownloadUrl = "https://example.invalid/SHA256SUMS",
                size = 200L,
            ),
        ),
    )

    private fun repositoryOf(
        api: GitHubReleaseApi,
        fetchText: suspend (String) -> String? = { null },
        repository: String = "owner/repo",
    ) = GitHubAppUpdateRepository(
        api = api,
        platform = AppPlatform.WINDOWS,
        fetchText = fetchText,
        repository = repository,
    )

    private fun apiReturning(dto: GitHubReleaseDto) = object : GitHubReleaseApi {
        override suspend fun latestRelease(owner: String, repo: String) = dto
    }

    private fun apiFailing(error: Throwable) = object : GitHubReleaseApi {
        override suspend fun latestRelease(owner: String, repo: String): GitHubReleaseDto =
            throw error
    }

    @Test
    fun `公開中の版を読む`() = runTest {
        val result = repositoryOf(apiReturning(release())).fetchLatest()
        val value = (result as AppResult.Success).value
        assertEquals(10702, value?.versionCode)
        assertEquals("1.7.2", value?.versionName)
        assertEquals(51_000_000L, value?.sizeBytes)
    }

    /**
     * **private のまま、またはレート制限。** どちらも利用者には何もできない
     * （無認証の GitHub API は 60回/時）。
     */
    @Test
    fun `401 と 403 も更新なしに畳む`() = runTest {
        listOf(401, 403).forEach { code ->
            val result = repositoryOf(apiFailing(IOException("HTTP $code"))).fetchLatest()
            assertTrue("$code で失敗にしない", result is AppResult.Success)
            assertNull((result as AppResult.Success).value)
        }
    }

    /** 圏外・遮断。**赤字を出さない。** */
    @Test
    fun `通信できなくても更新なし`() = runTest {
        val result = repositoryOf(apiFailing(IOException("unreachable"))).fetchLatest()
        assertNull((result as AppResult.Success).value)
    }

    @Test
    fun `リリースが無ければ更新なし`() = runTest {
        val result = repositoryOf(apiFailing(IOException("HTTP 404"))).fetchLatest()
        assertNull((result as AppResult.Success).value)
    }

    @Test
    fun `タグが読めなければ更新なし`() = runTest {
        val result = repositoryOf(apiReturning(release(tag = "latest"))).fetchLatest()
        assertNull((result as AppResult.Success).value)
    }

    /** `owner/repo` の形が違うとき。**fork で書き換え損じたら黙って止まる。** */
    @Test
    fun `配布元の形が違えば更新なし`() = runTest {
        listOf("", "owner", "owner/repo/extra", "/repo", "owner/").forEach { value ->
            val result = repositoryOf(apiReturning(release()), repository = value).fetchLatest()
            assertNull("$value は採らないはず", (result as AppResult.Success).value)
        }
    }

    // ---- 照合値 ----

    @Test
    fun `照合値を読んで載せる`() = runTest {
        val sums = "${"a".repeat(64)}  NutPlayer_v1.7.2_setup.exe"
        val result = repositoryOf(apiReturning(release()), fetchText = { sums }).fetchLatest()
        assertEquals("a".repeat(64), (result as AppResult.Success).value?.sha256)
    }

    /**
     * **照合値が取れなくても更新は進める**（決定8）。
     *
     * 止めると、`SHA256SUMS` を上げ忘れた版で**誰も更新できなくなる。**
     */
    @Test
    fun `照合値が取れなくても更新は進む`() = runTest {
        val result = repositoryOf(
            apiReturning(release()),
            fetchText = { throw IOException("boom") },
        ).fetchLatest()
        val value = (result as AppResult.Success).value
        assertEquals(10702, value?.versionCode)
        assertNull(value?.sha256)
    }

    /** 照合値の資産が無いリリース。**読みに行かない。** */
    @Test
    fun `照合値の資産が無ければ読みに行かない`() = runTest {
        val withoutSums = release().copy(
            assets = release().assets.filter { it.name != UpdateSource.CHECKSUM_ASSET_NAME },
        )
        val calls = mutableListOf<String>()
        val result = repositoryOf(
            apiReturning(withoutSums),
            fetchText = { url -> calls.add(url); null },
        ).fetchLatest()
        assertEquals(emptyList<String>(), calls)
        assertNull((result as AppResult.Success).value?.sha256)
    }
}
