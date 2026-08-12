package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.DesktopSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音声キャッシュ上限の選択肢（docs/adr/0046）。
 *
 * **画面を開くまで気づけない類の崩れをここで止める。**
 * Android 版の同名テスト（docs/adr/0030）と同じ狙いだが、既定値も刻みも別に決めている。
 */
class CacheLimitChoicesTest {

    /**
     * **既定値が選択肢に無いと2つ壊れる。**
     * 「（初期値）」の印がどこにも出ず、ラジオがどれも選ばれていない状態になる。
     */
    @Test
    fun `既定値が選択肢に含まれる`() {
        assertTrue(
            "既定値 ${DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES} が選択肢に無い",
            DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES in CACHE_LIMIT_CHOICES,
        )
    }

    @Test
    fun `既定値は8GB`() {
        assertEquals(8L * GIB, DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES)
    }

    @Test
    fun `選択肢は昇順で重複しない`() {
        assertEquals(CACHE_LIMIT_CHOICES.sorted(), CACHE_LIMIT_CHOICES)
        assertEquals(CACHE_LIMIT_CHOICES.distinct().size, CACHE_LIMIT_CHOICES.size)
    }

    /**
     * **選べる値が保存側の下限を割ってはいけない。**
     * 割ると、選んだ値と保存された値が食い違い、ラジオが選択と違う位置に付く。
     */
    @Test
    fun `選択肢はすべて保存側の下限以上`() {
        CACHE_LIMIT_CHOICES.forEach {
            assertTrue("$it が下限を割っている", it >= DesktopSettingsStore.MINIMUM_CACHE_LIMIT_BYTES)
        }
    }

    /** 印は定数から導く。既定値を変えたときに書き換え漏れが出ないこと。 */
    @Test
    fun `初期値の印は既定値にだけ付く`() {
        assertEquals(
            listOf(DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES),
            CACHE_LIMIT_CHOICES.filter { isDefaultCacheLimit(it) },
        )
    }

    @Test
    fun `大きさの表記は桁で切り替わる`() {
        assertEquals("8.0 GB", formatBytes(8L * GIB))
        assertEquals("512 MB", formatBytes(512L * 1024 * 1024))
    }
}
