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
     * **タグと資産の版が食い違っていてよい**（docs/adr/0078 決定1・2）。
     *
     * タグはただの札で、版は資産の名前から読む。
     * 以前はここで null を返すのが正しいと書いていたが、
     * **それだと片方のプラットフォームの更新が永久に届かなかった。**
     */
    @Test
    fun `タグと資産の版が食い違っても資産から読む`() {
        val mismatched = dto(tag = "v1.8.0", assets = listOf(asset("NutPlayer_v1.7.2_setup.exe")))
        val release = ReleaseAssets.toRelease(mismatched, AppPlatform.WINDOWS)
        assertEquals("1.7.2", release?.versionName)
        assertEquals(10702, release?.versionCode)
    }

    /** **タグが版として読めなくてもよい**（決定2）。書式を縛らない。 */
    @Test
    fun `タグが版でなくても読める`() {
        listOf("latest", "2026-12-11", "release", "").forEach { tag ->
            val release = ReleaseAssets.toRelease(dto(tag = tag), AppPlatform.WINDOWS)
            assertEquals("$tag で読めるはず", "1.7.2", release?.versionName)
        }
    }

    /**
     * **版の違う2つが1つの Release に同居できる**（決定1。これが本命）。
     *
     * Android と Windows の版は独立している（docs/adr/0036 決定4）。
     * タグから版を導いていた頃は、**片方が必ず食い違って更新が届かなかった。**
     */
    @Test
    fun `版の違う2つが同居できる`() {
        val mixed = dto(
            tag = "v1.7.2",
            assets = listOf(
                asset("NutPlayer_v1.7.0.apk"),
                asset("NutPlayer_v1.7.2_setup.exe"),
            ),
        )
        assertEquals("1.7.0", ReleaseAssets.toRelease(mixed, AppPlatform.ANDROID)?.versionName)
        assertEquals("1.7.2", ReleaseAssets.toRelease(mixed, AppPlatform.WINDOWS)?.versionName)
    }

    /**
     * 同じ形が複数あれば**版が一番大きいもの**（決定3）。
     *
     * **古いほうを掴むと「更新なし」と言うことになる。**
     */
    @Test
    fun `置き直しが残っていても新しい版を採る`() {
        val leftover = dto(
            assets = listOf(
                asset("NutPlayer_v1.6.1.apk"),
                asset("NutPlayer_v1.7.0.apk"),
                asset("NutPlayer_v1.5.0.apk"),
            ),
        )
        val release = ReleaseAssets.toRelease(leftover, AppPlatform.ANDROID)
        assertEquals("1.7.0", release?.versionName)
        assertEquals("https://example.invalid/NutPlayer_v1.7.0.apk", release?.downloadUrl)
    }

    /** **桁が規則から外れた資産は採らない。** `AppVersion` が 100 進で畳むため。 */
    @Test
    fun `版の桁が規則外なら採らない`() {
        listOf("NutPlayer_v1.7.100.apk", "NutPlayer_v1.7.apk", "NutPlayer_v1.7.0.1.apk").forEach {
            assertNull("$it は採らないはず", ReleaseAssets.toRelease(dto(assets = listOf(asset(it))), AppPlatform.ANDROID))
        }
    }

    /** **形の合わないものを拾わない**（決定3。`matchEntire` で見る）。 */
    @Test
    fun `デバッグ版や署名ファイルを掴まない`() {
        listOf(
            "NutPlayer_v1.7.0-debug.apk",
            "NutPlayer_v1.7.0.apk.sig",
            "old-NutPlayer_v1.7.0.apk",
            "NutPlayer_v1.7.0.aab",
        ).forEach {
            assertNull("$it は採らないはず", ReleaseAssets.toRelease(dto(assets = listOf(asset(it))), AppPlatform.ANDROID))
        }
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
