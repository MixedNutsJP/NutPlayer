package com.mixednuts.nutplayer.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ライセンス表記の中身を検める（docs/adr/0074 決定8）。
 *
 * **画面は触らない。** 純粋なデータなので JVM のテストで足りる
 * （`androidTest` と Robolectric は使わない方針。→ docs/06 §5）。
 */
class LicenseNoticeTest {

    @Test
    fun `空欄が無い`() {
        LicenseNotice.works.forEachIndexed { index, work ->
            assertTrue("$index 件目の名前が空", work.name.isNotBlank())
            assertTrue("${work.name} のライセンスが空", work.license.isNotBlank())
        }
        assertTrue(LicenseNotice.bundledRuntime.name.isNotBlank())
        assertTrue(LicenseNotice.bundledRuntime.license.isNotBlank())
    }

    @Test
    fun `同じ成果物を二度挙げない`() {
        val names = LicenseNotice.works.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }

    /**
     * **同梱 JRE を一覧に混ぜない。**
     *
     * あれは Windows だけに入るもので、ライセンスも GPL 系で性質が違う。
     * 混ぜると Android の画面に「同梱していない実行環境」が出る。
     */
    @Test
    fun `同梱ランタイムは一覧に含めない`() {
        assertFalse(LicenseNotice.works.any { it.name == LicenseNotice.bundledRuntime.name })
        assertTrue(LicenseNotice.bundledRuntime.license.contains("GPL"))
    }

    /**
     * **配布物に入らないものを挙げない**（docs/adr/0074 決定2）。
     *
     * JUnit は EPL-1.0、Turbine は Apache-2.0 だが、どちらもテストでしか使わない。
     * 挙げると「配っているものの告知」ではなくなる。
     */
    @Test
    fun `テスト専用の依存を挙げない`() {
        val listed = LicenseNotice.works.joinToString(" ") { it.name }
        listOf("JUnit", "Turbine", "ProGuard", "Inno Setup").forEach {
            assertFalse("$it は配布物に入らないので挙げない", listed.contains(it))
        }
    }

    /** miniaudio は同梱しているので、**必ず挙げる**（ソースを再配布している）。 */
    @Test
    fun `同梱している miniaudio を挙げる`() {
        assertTrue(LicenseNotice.works.any { it.name.contains("miniaudio") })
    }

    @Test
    fun `自作部分は MIT`() {
        assertEquals("MIT License", LicenseNotice.APP_LICENSE)
    }

    /** 全文の在りかを**必ず案内する。** 一覧だけでは帰属を果たしたことにならない。 */
    @Test
    fun `全文の在りかを案内する`() {
        assertTrue(LicenseNotice.WHERE_TO_READ_WINDOWS.contains("runtime/legal/"))
        assertTrue(LicenseNotice.WHERE_TO_READ_WINDOWS.contains("THIRD-PARTY-NOTICES.md"))
        assertTrue(LicenseNotice.WHERE_TO_READ_ANDROID.contains("THIRD-PARTY-NOTICES.md"))
    }
}
