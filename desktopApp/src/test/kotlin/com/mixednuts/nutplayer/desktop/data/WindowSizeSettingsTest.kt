package com.mixednuts.nutplayer.desktop.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 覚えた窓の大きさの扱い（docs/adr/0065 決定5）。
 *
 * **画面より大きい値が入っていることがある。** 外付けで広げたまま外した、
 * 解像度を変えた、設定ファイルを手で書き換えた ―― どれでも起きる。
 */
class WindowSizeSettingsTest {

    @Test
    fun `画面に収まる大きさはそのまま通す`() {
        val size = WindowSizeSettings(widthDp = 1280f, heightDp = 760f)

        assertEquals(size, size.fittedInto(availableWidthDp = 2560f, availableHeightDp = 1400f))
    }

    @Test
    fun `画面より大きければ画面まで落とす`() {
        val size = WindowSizeSettings(widthDp = 3000f, heightDp = 1800f)

        val fitted = size.fittedInto(availableWidthDp = 1920f, availableHeightDp = 1040f)

        assertEquals(1920f, fitted.widthDp, 0f)
        assertEquals(1040f, fitted.heightDp, 0f)
    }

    @Test
    fun `小さすぎる値は最小まで引き上げる`() {
        val size = WindowSizeSettings(widthDp = 10f, heightDp = 10f)

        val fitted = size.fittedInto(availableWidthDp = 1920f, availableHeightDp = 1040f)

        assertEquals(WindowSizeSettings.MINIMUM_WIDTH_DP, fitted.widthDp, 0f)
        assertEquals(WindowSizeSettings.MINIMUM_HEIGHT_DP, fitted.heightDp, 0f)
    }

    @Test
    fun `画面が最小より狭くても潰さない`() {
        // 窓が潰れて何も出せないよりは、はみ出す方がまし。
        val fitted = WindowSizeSettings.Default.fittedInto(availableWidthDp = 320f, availableHeightDp = 200f)

        assertEquals(WindowSizeSettings.MINIMUM_WIDTH_DP, fitted.widthDp, 0f)
        assertEquals(WindowSizeSettings.MINIMUM_HEIGHT_DP, fitted.heightDp, 0f)
    }
}
