package com.mixednuts.nutplayer.ui.screen.settings

import com.mixednuts.nutplayer.domain.repository.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音声キャッシュ上限の選択肢（docs/adr/0030）。
 *
 * 画面を開くまで気づけない類の崩れを、ここで止める。
 */
class CacheLimitChoicesTest {

    /**
     * **既定値が選択肢に無いと2つ壊れる。**
     * 「（初期値）」の印がどこにも出ず、「初期値に戻す」が一覧に無い値を選ぶため
     * ラジオがどれも選ばれていない状態になる。
     */
    @Test
    fun `既定値が選択肢に含まれる`() {
        assertTrue(
            "既定値 ${AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES} が選択肢に無い",
            AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES in CACHE_LIMIT_CHOICES,
        )
    }

    @Test
    fun `既定値は2GB`() {
        assertEquals(2L * 1024 * 1024 * 1024, AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES)
    }

    @Test
    fun `選択肢は昇順で重複しない`() {
        assertEquals(CACHE_LIMIT_CHOICES.sorted(), CACHE_LIMIT_CHOICES)
        assertEquals(CACHE_LIMIT_CHOICES.distinct().size, CACHE_LIMIT_CHOICES.size)
    }

    /** 0 や負値は上限として意味を成さない。 */
    @Test
    fun `選択肢はすべて正の値`() {
        CACHE_LIMIT_CHOICES.forEach { assertTrue("$it が正でない", it > 0) }
    }
}
