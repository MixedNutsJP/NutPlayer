package com.mixednuts.nutplayer.playback

import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * ストリーム URL の組み立て（docs/adr/0025）。
 *
 * 設定の読み出しを含まない純粋部分だけを叩く。
 */
class StreamUrlBuilderTest {

    private fun url(quality: StreamQuality): String =
        StreamUrlBuilder.streamUrl(BASE, TrackId(123), quality)

    @Test
    fun `middle はクエリを付ける`() {
        assertEquals("$BASE/api/v1/stream/123?quality=middle", url(StreamQuality.MIDDLE))
    }

    @Test
    fun `low はクエリを付ける`() {
        assertEquals("$BASE/api/v1/stream/123?quality=low", url(StreamQuality.LOW))
    }

    /**
     * **origin はクエリを付けない。**
     *
     * 省略時が origin という契約なので結果は同じだが、`CacheDataSource` の鍵は
     * URL 文字列そのもの。付けると既存の音声キャッシュが一斉に無効になる。
     */
    @Test
    fun `origin はクエリを付けない`() {
        assertEquals("$BASE/api/v1/stream/123", url(StreamQuality.ORIGIN))
    }

    @Test
    fun `origin の URL は quality を導入する前と同じ`() {
        assertFalse(url(StreamQuality.ORIGIN).contains("?"))
    }

    /** トークンは Authorization ヘッダで送る。URL には出さない（docs/adr/0005）。 */
    @Test
    fun `URL にトークンは含まれない`() {
        StreamQuality.entries.forEach { quality ->
            assertFalse(url(quality).contains("token", ignoreCase = true))
        }
    }

    private companion object {
        const val BASE = "https://nutstream.example.test"
    }
}
