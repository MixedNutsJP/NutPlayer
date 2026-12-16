package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.domain.library.LibrarySource

/**
 * 設定の面が読み書きする範囲だけを切り出したもの（docs/adr/0046・0056・0070）。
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

    /**
     * ライブラリの出所（docs/adr/0070 決定1・5）。
     *
     * **null は「まだ選んでいない」。** 既定でどちらかに寄せない。
     */
    val librarySource: LibrarySource?

    /**
     * 出所を変える。
     *
     * **ここは書くだけ。** 再生の停止と曲目の破棄は呼び出し側が行う
     * （docs/adr/0070 決定5。接続先の変更と同じ形）。
     */
    fun setLibrarySource(source: LibrarySource)

    /** オフラインの音源ルート。**空なら未設定。** */
    val offlineRoot: String

    /** 記録をどこまで出すか（docs/adr/0082 決定5）。**既定は標準。** */
    val logDetail: LogDetail

    /**
     * 記録の組を変える。
     *
     * **ここは書くだけ。** [Log][com.mixednuts.nutplayer.desktop.log.Log] への反映は
     * 呼び出し側が行う（接続先・出所の変更と同じ形）。
     */
    fun setLogDetail(detail: LogDetail)
}
