package com.mixednuts.nutplayer.desktop.ui.settings

/**
 * 設定画面に出す値（docs/adr/0046）。
 *
 * **秘匿値は載せない。** トークンは有無すら出す用が無いので持たない
 * （docs/03-detailed-design.md §3.6 と同じ扱い）。
 */
data class SettingsUiState(
    val serverBaseUrl: String,
    val cacheLimitBytes: Long,
    /** いま置き場が占めている大きさ。数え直すまでは古い値のまま。 */
    val cacheUsedBytes: Long,
    /** 数え直している最中か。ディスクを舐めるので一瞬ではない。 */
    val isMeasuring: Boolean,
) {
    companion object {
        fun initial(serverBaseUrl: String, cacheLimitBytes: Long): SettingsUiState = SettingsUiState(
            serverBaseUrl = serverBaseUrl,
            cacheLimitBytes = cacheLimitBytes,
            cacheUsedBytes = 0L,
            isMeasuring = true,
        )
    }
}
