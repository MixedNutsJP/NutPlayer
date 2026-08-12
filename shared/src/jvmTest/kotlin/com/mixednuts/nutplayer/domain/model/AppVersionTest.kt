package com.mixednuts.nutplayer.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 版の畳み方（docs/09-release.md §5、docs/adr/0054）。
 *
 * **文字列で比べると `1.10.0 < 1.9.0` になる**ので整数へ畳む。
 * Android の `versionCode` と同じ規則であることが要点。
 */
class AppVersionTest {

    @Test
    fun `位取りで畳む`() {
        assertEquals(10000, AppVersion.of("1.0.0").code)
        assertEquals(10203, AppVersion.of("1.2.3").code)
        assertEquals(123456, AppVersion.of("12.34.56").code)
        assertEquals(100, AppVersion.of("0.1.0").code)
    }

    @Test
    fun `文字列では逆転する順序が整数では正しくなる`() {
        // **これがこの型の存在理由。**
        assertTrue("1.10.0" < "1.9.0")
        assertTrue(AppVersion.of("1.10.0").code > AppVersion.of("1.9.0").code)
    }

    @Test
    fun `名前はそのまま持つ`() {
        // 表示に使うのは畳む前の値。`10000` を人に見せない。
        assertEquals("1.0.0", AppVersion.of("1.0.0").name)
    }

    private fun assertThrows(block: () -> Unit) {
        val thrown = runCatching(block).exceptionOrNull()
        assertTrue("落ちるはずが落ちなかった", thrown is IllegalArgumentException)
    }

    @Test
    fun `桁が3つでなければ落ちる`() {
        assertThrows { AppVersion.of("1.0") }
        assertThrows { AppVersion.of("1.0.0.0") }
    }

    @Test
    fun `桁が範囲外なら落ちる`() {
        // 100 進の位取りなので、100 以上は隣の桁へ食い込む。
        assertThrows { AppVersion.of("1.0.100") }
        assertThrows { AppVersion.of("0.1.-1") }
    }

    @Test
    fun `数字でない桁があれば落ちる`() {
        // **黙って丸めない。** 読めない版を「たぶんこれ」で通さない。
        assertThrows { AppVersion.of("1.0.0-beta") }
        assertThrows { AppVersion.of("v1.0.0") }
    }

    @Test
    fun `畳んだ値から元の名前を復元できる`() {
        // 位取りである以上ここは必ず戻る。戻らないなら規則が壊れている。
        listOf("1.0.0", "1.2.3", "12.34.56", "0.0.1").forEach { name ->
            val code = AppVersion.of(name).code
            val restored = generateSequence(code) { it / 100 }
                .take(3).map { it % 100 }
                .toList().asReversed().joinToString(".")
            assertEquals(name, restored)
        }
    }
}
