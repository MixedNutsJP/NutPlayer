package com.mixednuts.nutplayer.domain.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * ワンタイムコードをログへ漏らさない（docs/adr/0021 決定6）。
 *
 * `toString()` は例外メッセージや文字列テンプレートから**暗黙に**呼ばれる。
 * 値が見えていると、意図せず書いた1行のログで秘匿値が残る。
 */
class HandoffCodeTest {

    @Test
    fun `toString に値を含めない`() {
        val code = HandoffCode("super-secret-code")

        assertFalse(code.toString().contains("super-secret-code"))
    }

    @Test
    fun `文字列テンプレートに埋めても値が出ない`() {
        val code = HandoffCode("super-secret-code")

        assertFalse("受け取った: $code".contains("super-secret-code"))
    }

    @Test
    fun `値そのものは取り出せる`() {
        assertEquals("super-secret-code", HandoffCode("super-secret-code").value)
    }
}
