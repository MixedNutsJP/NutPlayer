package com.mixednuts.nutplayer.desktop.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 伏せるもの・伏せないもの（docs/adr/0082 決定6）。
 *
 * **伏せすぎも足りないのも駄目。**
 * 曲名とパスが消えると「どの曲で起きたか」が分からなくなり、
 * 鍵が残ると記録を渡せなくなる。
 */
class SecretMaskTest {

    private val mask = SecretMask()

    // ---- 伏せる ----

    @Test
    fun `Authorization ヘッダは丸ごと伏せる`() {
        val masked = mask.apply("[Send Request] Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abc.def")

        assertEquals("[Send Request] Authorization: *****", masked)
    }

    @Test
    fun `トークンの欄は頭も残さない`() {
        val masked = mask.apply("""{"access_token":"eyJhbGciOiJIUzI1NiJ9","expires_in":3600}""")

        assertFalse(masked.contains("eyJ"))
        assertTrue(masked.contains("*****"))
        // **関係ない欄は残す。** 全部伏せると何が返ってきたか分からない。
        assertTrue(masked.contains("expires_in"))
    }

    @Test
    fun `パスワードは伏せる`() {
        assertFalse(mask.apply("password=hunter2").contains("hunter2"))
        assertFalse(mask.apply("""{"password": "hunter2"}""").contains("hunter2"))
    }

    @Test
    fun `引き継ぎコードは伏せる`() {
        assertFalse(mask.apply("handoff_code=ABCD-1234").contains("ABCD"))
    }

    @Test
    fun `問い合わせ文字列に載った鍵は伏せる`() {
        val masked = mask.apply("[Send Request] https://example.invalid/api/v1/stream?token=abc123 GET")

        assertEquals("[Send Request] https://example.invalid/api/v1/stream?token=***** GET", masked)
    }

    @Test
    fun `サーバのユーザ名は頭と尻だけ残す`() {
        val masked = mask.apply("SESSION [user=tukasa, device=DESKTOP]")

        assertEquals("SESSION [user=t***a, device=DESKTOP]", masked)
    }

    @Test
    fun `短いユーザ名は全部伏せる`() {
        // 頭と尻を残すと元の文字列そのものになる。
        assertEquals("user=*****", mask.apply("user=ab"))
        assertEquals("user=*****", mask.apply("user=a"))
    }

    // ---- 伏せない ----

    /**
     * **これがいちばん大事な試験。**
     *
     * サーバのユーザ名と OS のユーザ名が同じでも、パスは壊れてはいけない。
     * 値ではなく欄の名前で引っ掛けているのはこのため（決定6）。
     */
    @Test
    fun `利用者の名前が入ったパスは壊さない`() {
        val line = """PLAY [track=1575, C:\Users\tukasa\Music\アルバム\01 曲名.flac]"""

        assertEquals(line, mask.apply(line))
    }

    @Test
    fun `ヘッダの USER は伏せない`() {
        // OS のユーザ名。**パスに出るので伏せても意味が無い**（決定6）。
        assertEquals("USER [tukasa]", mask.apply("USER [tukasa]"))
    }

    @Test
    fun `曲名もアルバム名も伏せない`() {
        val line = "PLAY [七つの大罪 / 第3楽章 (Remastered), 96000Hz]"

        assertEquals(line, mask.apply(line))
    }

    @Test
    fun `サーバのホスト名は伏せない`() {
        val line = "[Send Request] https://example.invalid/api/v1/tracks GET"

        assertEquals(line, mask.apply(line))
    }

    @Test
    fun `伏せるものが無ければ何も変えない`() {
        val line = "AUDIO [スピーカー (TOPPING USB DAC), 96000Hz, 2ch, Shared, 960 frames（10.0ms）]"

        assertEquals(line, mask.apply(line))
    }

    @Test
    fun `伏せた跡は残す`() {
        // **消さない。** 元から無かったのか伏せたのかが分からなくなる。
        assertTrue(mask.apply("token=abc").contains("*****"))
    }
}
