package com.mixednuts.nutplayer.desktop.data

/**
 * 設定画面が触る範囲だけを切り出したもの（docs/adr/0046）。
 *
 * [DesktopSettingsStore] をそのまま渡さないのは2つの理由から。
 *
 * - **保存先が `%LOCALAPPDATA%`。** テストから触ると利用者の設定を書き換えてしまう
 * - 設定画面が読み書きするのはここに並ぶ2つだけで、それ以上を見せる理由が無い
 *
 * 接続先の**読み取り**は `ServerUrlProvider`（`shared`）と重なるが、
 * あちらは通信層が宛先を解決するための口で `suspend`。ここは画面に出すためのもの。
 */
interface AudioCacheSettings {

    /** 接続先。画面に出すだけで、ここからは変えない。 */
    val serverBaseUrl: String

    /** 音声キャッシュの上限。 */
    val audioCacheLimitBytes: Long

    fun setAudioCacheLimitBytes(bytes: Long)
}
