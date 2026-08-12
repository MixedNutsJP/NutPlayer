package com.mixednuts.nutplayer.domain.model

/**
 * 接続種別ごとの音質設定（docs/adr/0025）。
 *
 * **設定を1つにして「Wi-Fi なら常に原音」と固定しない。** 従量制の Wi-Fi は普通に存在し、
 * 逆に無制限プランでモバイルでも原音を望む利用者もいる。どちらも利用者にしか判断できない。
 *
 * [resolve] を純粋関数にしてあるので、出し分けの規則は端末なしで検証できる。
 */
data class StreamQualityPreference(
    val onUnmetered: StreamQuality,
    val onMetered: StreamQuality,
) {
    fun resolve(metered: Boolean): StreamQuality = if (metered) onMetered else onUnmetered

    companion object {
        /**
         * 既定。Wi-Fi は原音（docs/adr/0002 の方針を維持）、モバイルは 320kbps。
         * 原音のままだと1時間で数百MB〜1GB を使う。
         */
        val Default: StreamQualityPreference = StreamQualityPreference(
            onUnmetered = StreamQuality.ORIGIN,
            onMetered = StreamQuality.MIDDLE,
        )
    }
}
