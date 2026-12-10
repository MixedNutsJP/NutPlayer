package com.mixednuts.nutplayer.update

import com.mixednuts.nutplayer.domain.model.AppPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * GitHub のリリースを [com.mixednuts.nutplayer.domain.model.AppRelease] へ読み替える規則
 * （docs/adr/0075 決定7・8・9）。
 *
 * **ここが「更新なしに畳む」判断の本体。** 通信は別の層なので、
 * 規則だけを JVM のテストで固定する。
 */
class ReleaseAssetsTest {

    private fun asset(name: String, size: Long = 100L) = GitHubAssetDto(
        name = name,
        browserDownloadUrl = "https://example.invalid/$name",
        size = size,
    )

    private fun dto(
        tag: String = "v1.7.2",
        assets: List<GitHubAssetDto> = listOf(
            asset("NutPlayer_v1.7.2_setup.exe"),
            asset("NutPlayer_v1.7.2.apk"),
        ),
        draft: Boolean = false,
        prerelease: Boolean = false,
        body: String? = null,
    ) = GitHubReleaseDto(
        tagName = tag,
        body = body,
        draft = draft,
        prerelease = prerelease,
        assets = assets,
    )

    // ---- 版 ----

    @Test
    fun `タグから版を導く`() {
        val version = ReleaseAssets.versionOf("v1.7.2")
        assertEquals("1.7.2", version?.name)
        assertEquals(10702, version?.code)
    }

    /** **`v` が無いタグは採らない。** 書式を仕様として縛る（決定7）。 */
    @Test
    fun `v が無いタグは読まない`() {
        assertNull(ReleaseAssets.versionOf("1.7.2"))
    }

    /** `AppVersion.of` は規則外で例外を投げる。**ここが受けて畳む。** */
    @Test
    fun `読めないタグは null`() {
        listOf("v1.7", "v1.7.2.3", "vabc", "v1.7.x", "v", "v1.7.100").forEach {
            assertNull("$it は読めないはず", ReleaseAssets.versionOf(it))
        }
    }

    @Test
    fun `前後の空白を落とす`() {
        assertEquals("1.7.2", ReleaseAssets.versionOf("  v1.7.2  ")?.name)
    }

    // ---- 資産の選び方 ----

    @Test
    fun `Windows は setup exe を選ぶ`() {
        val release = ReleaseAssets.toRelease(dto(), AppPlatform.WINDOWS)
        assertEquals(
            "https://example.invalid/NutPlayer_v1.7.2_setup.exe",
            release?.downloadUrl,
        )
        assertEquals(10702, release?.versionCode)
    }

    @Test
    fun `Android は apk を選ぶ`() {
        val release = ReleaseAssets.toRelease(dto(), AppPlatform.ANDROID)
        assertEquals("https://example.invalid/NutPlayer_v1.7.2.apk", release?.downloadUrl)
    }

    /**
     * **片方だけ公開されている状態は正常**（決定9）。
     * Windows を上げて Android を上げていない版はありうる。
     */
    @Test
    fun `自分の資産が無ければ null`() {
        val windowsOnly = dto(assets = listOf(asset("NutPlayer_v1.7.2_setup.exe")))
        assertNull(ReleaseAssets.toRelease(windowsOnly, AppPlatform.ANDROID))
    }

    /**
     * **版まで込みの名前で引く。**
     *
     * 拡張子だけで選ぶと、同じリリースに置いた別物（古い版の置き直し、
     * デバッグ版）を掴む余地が残る。タグと配布物の食い違いもここで落ちる。
     */
    @Test
    fun `タグと資産の版が食い違えば null`() {
        val mismatched = dto(tag = "v1.8.0", assets = listOf(asset("NutPlayer_v1.7.2_setup.exe")))
        assertNull(ReleaseAssets.toRelease(mismatched, AppPlatform.WINDOWS))
    }

    @Test
    fun `デバッグ版を掴まない`() {
        val withDebug = dto(assets = listOf(asset("NutPlayer_v1.7.2-debug.apk")))
        assertNull(ReleaseAssets.toRelease(withDebug, AppPlatform.ANDROID))
    }

    // ---- 配らないもの ----

    /** **API の既定に寄りかからず自分で見る**（決定7）。 */
    @Test
    fun `下書きは配らない`() {
        assertNull(ReleaseAssets.toRelease(dto(draft = true), AppPlatform.WINDOWS))
    }

    @Test
    fun `事前公開は配らない`() {
        assertNull(ReleaseAssets.toRelease(dto(prerelease = true), AppPlatform.WINDOWS))
    }

    // ---- 照合値 ----

    @Test
    fun `SHA256SUMS から自分の行を引く`() {
        val sums = """
            ${"a".repeat(64)}  NutPlayer_v1.7.2_setup.exe
            ${"b".repeat(64)}  NutPlayer_v1.7.2.apk
        """.trimIndent()
        assertEquals("a".repeat(64), ReleaseAssets.sha256Of(sums, "NutPlayer_v1.7.2_setup.exe"))
        assertEquals("b".repeat(64), ReleaseAssets.sha256Of(sums, "NutPlayer_v1.7.2.apk"))
    }

    /** `sha256sum` はバイナリを `*` 付きで出す。**そのまま置ける形にする。** */
    @Test
    fun `バイナリ印を受ける`() {
        val sums = "${"c".repeat(64)} *NutPlayer_v1.7.2.apk"
        assertEquals("c".repeat(64), ReleaseAssets.sha256Of(sums, "NutPlayer_v1.7.2.apk"))
    }

    /**
     * **64桁の16進でなければ採らない。**
     *
     * 壊れた行を照合値として使うと、**正しい配布物を「壊れている」と言って弾く。**
     */
    @Test
    fun `壊れた行は採らない`() {
        listOf(
            "deadbeef  NutPlayer_v1.7.2.apk",
            "${"z".repeat(64)}  NutPlayer_v1.7.2.apk",
            "NutPlayer_v1.7.2.apk",
        ).forEach {
            assertNull("$it は採らないはず", ReleaseAssets.sha256Of(it, "NutPlayer_v1.7.2.apk"))
        }
    }

    @Test
    fun `該当が無ければ null`() {
        val sums = "${"a".repeat(64)}  NutPlayer_v1.7.2_setup.exe"
        assertNull(ReleaseAssets.sha256Of(sums, "NutPlayer_v1.7.2.apk"))
    }

    /** 照合値が無くても**更新は進む**（決定8）。大きさの確認は残る。 */
    @Test
    fun `照合値が無くても読み替える`() {
        val release = ReleaseAssets.toRelease(dto(), AppPlatform.WINDOWS, checksums = null)
        assertEquals(10702, release?.versionCode)
        assertNull(release?.sha256)
        assertEquals(100L, release?.sizeBytes)
    }

    @Test
    fun `照合値を読み替えに載せる`() {
        val sums = "${"a".repeat(64)}  NutPlayer_v1.7.2_setup.exe"
        val release = ReleaseAssets.toRelease(dto(), AppPlatform.WINDOWS, checksums = sums)
        assertEquals("a".repeat(64), release?.sha256)
    }

    @Test
    fun `照合値の資産の在りかを引く`() {
        val withSums = dto(
            assets = listOf(asset("NutPlayer_v1.7.2_setup.exe"), asset("SHA256SUMS")),
        )
        assertEquals("https://example.invalid/SHA256SUMS", ReleaseAssets.checksumUrlOf(withSums))
        assertNull(ReleaseAssets.checksumUrlOf(dto()))
    }

    // ---- 更新内容 ----

    @Test
    fun `空の本文は notes にしない`() {
        assertNull(ReleaseAssets.toRelease(dto(body = "   "), AppPlatform.WINDOWS)?.notes)
        assertNull(ReleaseAssets.toRelease(dto(body = null), AppPlatform.WINDOWS)?.notes)
    }

    @Test
    fun `本文を notes に載せる`() {
        val release = ReleaseAssets.toRelease(dto(body = "  直した点\n"), AppPlatform.WINDOWS)
        assertEquals("直した点", release?.notes)
    }
}
