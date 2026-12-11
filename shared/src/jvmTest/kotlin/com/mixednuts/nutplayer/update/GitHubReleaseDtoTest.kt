package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **GitHub が実際に返す応答**を読めるか（docs/adr/0075 決定5・docs/adr/0078）。
 *
 * ## なぜ別に要るか
 *
 * [ReleaseAssetsTest] は資産の選び方を見るもので、**DTO を手で組んでいる。**
 * つまり「GitHub の応答がその DTO になる」ところは誰も確かめていなかった。
 * public にするまで叩けなかったので、**1.9.0 を出した 2026-12-11 まで未検証だった。**
 *
 * ## 下の JSON は実物
 *
 * `api.github.com/repos/MixedNutsJP/NutPlayer/releases/latest` の応答から、
 * **鍵をひとつも削らずに**値だけ短くしたもの。トップに 20 個、資産に 14 個ある。
 *
 * **`immutable`（トップ）と `digest`（資産）は後から増えた鍵。**
 * `ignoreUnknownKeys` を外すとここで落ちる。`uploader` と `author` は入れ子の
 * オブジェクトなので、**未知の鍵を飛ばすだけでは足りず、構造ごと飛ばせる必要がある。**
 */
class GitHubReleaseDtoTest {

    /** 読み手は実物と同じ設定にする（`DesktopNetwork.json` / Android 側も同じ）。 */
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `実物の応答を読める`() {
        val dto = json.decodeFromString<GitHubReleaseDto>(REAL_RESPONSE)

        assertEquals("v1.9.0", dto.tagName)
        assertFalse(dto.draft)
        assertFalse(dto.prerelease)
        assertEquals(3, dto.assets.size)
        assertNotNull(dto.body)
    }

    @Test
    fun `資産の名前と在りかと大きさを読める`() {
        val dto = json.decodeFromString<GitHubReleaseDto>(REAL_RESPONSE)
        val installer = dto.assets.single { it.name.endsWith("_setup.exe") }

        assertEquals("NutPlayer_v1.9.0_setup.exe", installer.name)
        assertEquals(53528553L, installer.size)
        assertTrue(
            "落とし先が releases/download を指していない: ${installer.browserDownloadUrl}",
            installer.browserDownloadUrl.endsWith(
                "/releases/download/v1.9.0/NutPlayer_v1.9.0_setup.exe",
            ),
        )
    }

    /**
     * **タグではなく資産名から版を読む**（docs/adr/0078）。
     *
     * 実物の応答で両方の platform が解決できることを見る。
     */
    @Test
    fun `実物の応答から両方の版が解決できる`() {
        val dto = json.decodeFromString<GitHubReleaseDto>(REAL_RESPONSE)

        val windows = ReleaseAssets.toRelease(dto, AppPlatform.WINDOWS)
        val android = ReleaseAssets.toRelease(dto, AppPlatform.ANDROID)

        assertEquals("1.9.0", windows?.versionName)
        assertEquals("1.9.0", android?.versionName)
        assertTrue(
            "Windows がインストーラを指していない: ${windows?.downloadUrl}",
            windows?.downloadUrl?.endsWith("NutPlayer_v1.9.0_setup.exe") == true,
        )
        assertTrue(
            "Android が APK を指していない: ${android?.downloadUrl}",
            android?.downloadUrl?.endsWith("NutPlayer_v1.9.0.apk") == true,
        )
        assertEquals("大きさを引けていない", 53528553L, windows?.sizeBytes)
    }

    /** `SHA256SUMS` は platform の資産として掴まない。 */
    @Test
    fun `SHA256SUMS を資産として採らない`() {
        val dto = json.decodeFromString<GitHubReleaseDto>(REAL_RESPONSE)

        assertTrue(dto.assets.any { it.name == UpdateSource.CHECKSUM_ASSET_NAME })
        assertEquals(
            "SHA256SUMS",
            dto.assets.single { it.name == UpdateSource.CHECKSUM_ASSET_NAME }.name,
        )
        assertFalse(
            "照合値のファイルを配布物として掴んだ",
            listOf(AppPlatform.WINDOWS, AppPlatform.ANDROID).any { platform ->
                ReleaseAssets.toRelease(dto, platform)
                    ?.downloadUrl
                    ?.endsWith(UpdateSource.CHECKSUM_ASSET_NAME) == true
            },
        )
    }

    /** 増えた鍵で落ちないことを、**鍵だけの応答**でも見る。 */
    @Test
    fun `知らない鍵が増えても読める`() {
        val withFutureKeys = """
            {
              "tag_name": "v2.0.0",
              "draft": false,
              "prerelease": false,
              "something_new": {"nested": [1, 2, {"deeper": true}]},
              "assets": [
                {
                  "name": "NutPlayer_v2.0.0_setup.exe",
                  "browser_download_url": "https://example.invalid/x",
                  "size": 1,
                  "brand_new_field": null
                }
              ]
            }
        """.trimIndent()

        val dto = json.decodeFromString<GitHubReleaseDto>(withFutureKeys)

        assertEquals("v2.0.0", dto.tagName)
        assertEquals(1, dto.assets.size)
    }

    private companion object {
        /**
         * 実物（2026-12-11 の v1.9.0）。**鍵は削っていない。**
         *
         * 値を短くしただけなので、**鍵が増えたときにここを更新すれば
         * 「実物で落ちるか」を手元で確かめられる。**
         */
        val REAL_RESPONSE = """
            {
              "url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/releases/1",
              "assets_url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/releases/1/assets",
              "upload_url": "https://uploads.github.com/repos/MixedNutsJP/NutPlayer/releases/1/assets{?name,label}",
              "html_url": "https://github.com/MixedNutsJP/NutPlayer/releases/tag/v1.9.0",
              "id": 1,
              "author": {
                "login": "MixedNutsJP",
                "id": 204483627,
                "node_id": "U_kgDO",
                "avatar_url": "https://avatars.githubusercontent.com/u/204483627?v=4",
                "gravatar_id": "",
                "url": "https://api.github.com/users/MixedNutsJP",
                "type": "User",
                "user_view_type": "public",
                "site_admin": false
              },
              "node_id": "RE_kwDO",
              "tag_name": "v1.9.0",
              "target_commitish": "main",
              "name": "v1.9.0",
              "draft": false,
              "immutable": false,
              "prerelease": false,
              "created_at": "2026-12-11T13:16:00Z",
              "published_at": "2026-12-11T13:20:00Z",
              "assets": [
                {
                  "url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/releases/assets/1",
                  "id": 1,
                  "node_id": "RA_kwDO",
                  "name": "NutPlayer_v1.9.0.apk",
                  "label": null,
                  "uploader": {
                    "login": "MixedNutsJP",
                    "id": 204483627,
                    "type": "User",
                    "site_admin": false
                  },
                  "content_type": "application/vnd.android.package-archive",
                  "state": "uploaded",
                  "size": 17029093,
                  "digest": "sha256:5d1afa12e44adf6cb17ecf49a6bd8a85a64feb6c3c00514ff2269d4a017a2033",
                  "download_count": 0,
                  "created_at": "2026-12-11T13:20:00Z",
                  "updated_at": "2026-12-11T13:20:00Z",
                  "browser_download_url": "https://github.com/MixedNutsJP/NutPlayer/releases/download/v1.9.0/NutPlayer_v1.9.0.apk"
                },
                {
                  "url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/releases/assets/2",
                  "id": 2,
                  "node_id": "RA_kwDO",
                  "name": "NutPlayer_v1.9.0_setup.exe",
                  "label": null,
                  "uploader": {
                    "login": "MixedNutsJP",
                    "id": 204483627,
                    "type": "User",
                    "site_admin": false
                  },
                  "content_type": "application/x-msdownload",
                  "state": "uploaded",
                  "size": 53528553,
                  "digest": "sha256:63ffe346b353bd213d110af5ab2bbd5d7046c3a7eece91bdd7d69a4d3e2f9025",
                  "download_count": 0,
                  "created_at": "2026-12-11T13:20:00Z",
                  "updated_at": "2026-12-11T13:20:00Z",
                  "browser_download_url": "https://github.com/MixedNutsJP/NutPlayer/releases/download/v1.9.0/NutPlayer_v1.9.0_setup.exe"
                },
                {
                  "url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/releases/assets/3",
                  "id": 3,
                  "node_id": "RA_kwDO",
                  "name": "SHA256SUMS",
                  "label": null,
                  "uploader": {
                    "login": "MixedNutsJP",
                    "id": 204483627,
                    "type": "User",
                    "site_admin": false
                  },
                  "content_type": "application/octet-stream",
                  "state": "uploaded",
                  "size": 179,
                  "digest": null,
                  "download_count": 0,
                  "created_at": "2026-12-11T13:20:00Z",
                  "updated_at": "2026-12-11T13:20:00Z",
                  "browser_download_url": "https://github.com/MixedNutsJP/NutPlayer/releases/download/v1.9.0/SHA256SUMS"
                }
              ],
              "tarball_url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/tarball/v1.9.0",
              "zipball_url": "https://api.github.com/repos/MixedNutsJP/NutPlayer/zipball/v1.9.0",
              "body": "落としてきた音楽ファイルの既定アプリとして使えるようになりました。"
            }
        """.trimIndent()
    }
}
