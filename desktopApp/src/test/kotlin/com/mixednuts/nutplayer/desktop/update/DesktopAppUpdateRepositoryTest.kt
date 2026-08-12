package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.remote.ErrorMapper
import com.mixednuts.nutplayer.remote.api.NutPlayerApi
import com.mixednuts.nutplayer.remote.dto.AppReleaseDto
import com.mixednuts.nutplayer.remote.dto.SyncResponseDto
import com.mixednuts.nutplayer.remote.dto.TrackDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * サーバの応答を信じる条件（docs/adr/0054 決定5）。
 *
 * **`platform` を知らないサーバは引数を黙って無視する。**
 * そのとき返るのは APK の版情報で、信じると
 * 「APK を setup.exe として実行する」ところまで一直線に進む。
 */
class DesktopAppUpdateRepositoryTest {

    @Test
    fun `windows と名乗る応答は信じる`() {
        val release = repositoryFor(dto(platform = "windows", code = 10100)).fetch()

        assertEquals(10100, release?.versionCode)
    }

    @Test
    fun `platform を名乗らない応答は捨てる`() {
        /*
         * **これが実害のある経路。** サーバが未対応の間、`?platform=windows` は
         * 無視されて APK の版情報（version_code 10300）が返る。
         * 信じると「1.3.0 があります」と出し、APK を実行しに行く。
         */
        val release = repositoryFor(dto(platform = null, code = 10300)).fetch()

        assertNull(release)
    }

    @Test
    fun `別の platform を名乗る応答も捨てる`() {
        val release = repositoryFor(dto(platform = "android", code = 10300)).fetch()

        assertNull(release)
    }

    @Test
    fun `捨てるときも失敗にしない`() {
        // サーバが対応するまでの間はこれが**正常な状態**。赤字を出さない。
        val result = repositoryFor(dto(platform = "android", code = 10300)).fetchResult()

        assertEquals(AppResult.Success(null), result)
    }

    private fun dto(platform: String?, code: Int) = AppReleaseDto(
        platform = platform,
        versionCode = code,
        versionName = "1.2.3",
        sha256 = "abc",
        sizeBytes = 100L,
    )

    private fun repositoryFor(dto: AppReleaseDto) = DesktopAppUpdateRepository(
        api = FakeApi(dto),
        errorMapper = ErrorMapper(Json { ignoreUnknownKeys = true }),
    )

    private fun DesktopAppUpdateRepository.fetch() =
        (fetchResult() as AppResult.Success).value

    private fun DesktopAppUpdateRepository.fetchResult() = runBlocking { fetchLatest() }

    /** 版の照会だけを答える。他は呼ばれたら落とす（呼ばれないことも確かめたい）。 */
    private class FakeApi(private val release: AppReleaseDto) : NutPlayerApi {

        override suspend fun latestAppRelease(platform: String): AppReleaseDto = release

        override suspend fun sync(since: String?, limit: Int): SyncResponseDto =
            throw UnsupportedOperationException("この試験では呼ばない")

        override suspend fun getTrack(id: Long): TrackDto =
            throw UnsupportedOperationException("この試験では呼ばない")
    }
}
