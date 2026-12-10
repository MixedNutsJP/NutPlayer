package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新の有無の判定（docs/adr/0031）。
 *
 * **`versionName` で比べてはいけない。** 文字列比較では `1.10.0 < 1.9.0` になる。
 * 判定が `versionCode` だけに依っていることを固定する。
 */
class AppReleaseTest {

    private fun release(code: Int, name: String = "x") = AppRelease(
        versionCode = code,
        versionName = name,
        downloadUrl = "https://example.invalid/NutPlayer.apk",
        notes = null,
        sha256 = null,
        sizeBytes = null,
    )

    @Test
    fun `大きければ新しい`() {
        assertTrue(release(10200).isNewerThan(10100))
    }

    /** 同じ版を配り直したときに「更新があります」と出し続けない。 */
    @Test
    fun `同じなら新しくない`() {
        assertFalse(release(10100).isNewerThan(10100))
    }

    /** 差し戻したときに巻き戻す更新を出さない。 */
    @Test
    fun `小さければ新しくない`() {
        assertFalse(release(10000).isNewerThan(10100))
    }

    /**
     * `1.9.0` (10900) の次が `1.10.0` (11000)。
     * 文字列で比べると `"1.10.0" < "1.9.0"` になり、更新を取りこぼす。
     */
    @Test
    fun `桁上がりを取りこぼさない`() {
        assertTrue(release(11000, "1.10.0").isNewerThan(10900))
    }
}
