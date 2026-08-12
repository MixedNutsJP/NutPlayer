package com.mixednuts.nutplayer.desktop.data

/**
 * 設定の面が読み書きする範囲だけを切り出したもの（docs/adr/0046・0056）。
 *
 * [DesktopSettingsStore] をそのまま渡さないのは2つの理由から。
 *
 * - **保存先が `%LOCALAPPDATA%`。** テストから触ると利用者の設定を書き換えてしまう
 * - 設定の面が触るのはここに並ぶ2つだけで、それ以上を見せる理由が無い
 *
 * 接続先の**読み取り**は `ServerUrlProvider`（`shared`）と重なるが、
 * あちらは通信層が宛先を解決するための口で `suspend`。ここは画面に出すためのもの。
 */
interface EditableSettings {

    /** 接続先。**空なら未設定。** */
    val serverBaseUrl: String

    /**
     * 接続先を変える。
     *
     * **ここは書くだけ。** セッションと落とした音源の始末は呼び出し側が行う
     * （docs/adr/0056 決定2）。
     */
    fun setServerBaseUrl(url: String)

    /** 音声キャッシュの上限。 */
    val audioCacheLimitBytes: Long

    fun setAudioCacheLimitBytes(bytes: Long)
}
