package com.mixednuts.nutplayer.desktop.data

/**
 * 名前を付けて読み書きする置き場（docs/adr/0055）。
 *
 * **[DesktopStorage] を直に触らせないための境界。**
 * 実体はファイルだが、プレイリストの保持を試験するのに
 * `%LOCALAPPDATA%` を汚す必要は無い。
 */
interface FileStore {

    /** 無ければ null。 */
    fun read(fileName: String): String?

    /** **原子的に置き換えること。** 途中で落ちても半端な内容を残さない。 */
    fun write(fileName: String, content: String)

    fun delete(fileName: String)
}
