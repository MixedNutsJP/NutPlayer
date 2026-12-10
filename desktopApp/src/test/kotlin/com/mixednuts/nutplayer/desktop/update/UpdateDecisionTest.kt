package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.model.AppVersion
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 更新があるかどうかの判定（docs/adr/0054 決定2）。
 *
 * **「分からない」を「更新なし」に畳まない**のが要点。
 * 畳むと、版が読めない不備が静かに隠れる。
 */
class UpdateDecisionTest {

    @Test
    fun `サーバの版が新しければ更新あり`() {
        val release = release(code = 10100, name = "1.1.0")

        assertEquals(
            UpdateState.Available(release),
            UpdateDecision.of(AppVersion.of("1.0.0"), release),
        )
    }

    @Test
    fun `同じ版なら更新なし`() {
        // **等しいときは新しくない。** 同じ版を配り直しても言い続けない。
        assertEquals(
            UpdateState.UpToDate,
            UpdateDecision.of(AppVersion.of("1.0.0"), release(10000, "1.0.0")),
        )
    }

    @Test
    fun `サーバの版が古ければ更新なし`() {
        assertEquals(
            UpdateState.UpToDate,
            UpdateDecision.of(AppVersion.of("1.1.0"), release(10000, "1.0.0")),
        )
    }

    @Test
    fun `未公開は更新なし`() {
        /*
         * サーバが `?platform=windows` へ未対応の間もここへ来る。
         * **失敗ではない**ので赤字を出さない（docs/adr/0031）。
         */
        assertEquals(UpdateState.UpToDate, UpdateDecision.of(AppVersion.of("1.0.0"), null))
    }

    @Test
    fun `自分の版が分からなければ確認そのものをしない`() {
        // **更新なしとは別物。** 直せる不備なので区別して出す。
        assertEquals(UpdateState.VersionUnknown, UpdateDecision.of(null, release(10100, "1.1.0")))
        assertEquals(UpdateState.VersionUnknown, UpdateDecision.of(null, null))
    }

    @Test
    fun `桁上がりを跨いでも正しく比べる`() {
        // **文字列比較なら `1.10.0 < 1.9.0` になる**ところ。
        assertEquals(
            UpdateState.Available(release(11000, "1.10.0")),
            UpdateDecision.of(AppVersion.of("1.9.0"), release(11000, "1.10.0")),
        )
    }

    private fun release(code: Int, name: String) = AppRelease(
        versionCode = code,
        versionName = name,
        downloadUrl = "https://example.invalid/NutPlayer_v$name" + "_setup.exe",
        notes = null,
        sha256 = null,
        sizeBytes = null,
    )
}
