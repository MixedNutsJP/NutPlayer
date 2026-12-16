package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.desktop.log.Log
import kotlinx.serialization.json.Json

/**
 * プレイリストの読み書き（docs/adr/0055）。
 *
 * **Room の代わりに置くのはこの層だけ。** 上（`PlaylistRepository`）から見ると
 * 「読める・書ける」以上のことはしていない。
 *
 * 書き込みは [DesktopStorage] の tmp + move に乗るので**原子的**。
 * 途中で落ちても、前の内容が丸ごと残るか新しい内容が丸ごと入るかのどちらか。
 */
class PlaylistStore(
    private val storage: FileStore = DesktopStorage,
    /**
     * **出所ごとに入れ物を分ける**（docs/adr/0070 決定2）。
     *
     * プレイリストは素の `track_id` を持っている（docs/05 §1.2）。
     * オンラインとオフラインで id の作り方が違うので、同じファイルに混ぜると
     * **オンラインで作った行がオフラインの別の曲を引き当てる。**
     *
     * 入れ物を分けておけば、それが起こり得ない。
     */
    private val fileName: String = ONLINE_FILE_NAME,
) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * 読む。**壊れていても落ちない。**
     *
     * 読めなかったものは消さずに退避する。プレイリストはサーバに複製が無く
     * （docs/adr/0015）、**捨てたら二度と戻らない。**
     * 空で上書きするより、手で救える形で残すほうがよい。
     */
    fun read(): StoredPlaylists {
        val raw = storage.read(fileName) ?: return StoredPlaylists.Empty

        val parsed = runCatching { json.decodeFromString<StoredPlaylists>(raw) }.getOrNull()
        if (parsed == null) {
            quarantine(raw, reason = "読めない")
            return StoredPlaylists.Empty
        }

        /*
         * **知らない版は読まない。** 将来の版が書いた形を古い版が推測で読むと、
         * 中身を落としたまま上書きしてしまう。
         */
        if (parsed.version > StoredPlaylists.CURRENT_VERSION) {
            quarantine(raw, reason = "新しい版 (${parsed.version})")
            return StoredPlaylists.Empty
        }

        return migrate(parsed)
    }

    fun write(playlists: StoredPlaylists) {
        storage.write(fileName, json.encodeToString(StoredPlaylists.serializer(), playlists))
    }

    /**
     * 古い保存形を現在の形へ移す。
     *
     * **いまは版が1つしかないので何もしない。** 置いてあるのは、
     * 次に形を変えるときに「どこに書くか」を迷わせないため。
     */
    private fun migrate(stored: StoredPlaylists): StoredPlaylists = when (stored.version) {
        StoredPlaylists.CURRENT_VERSION -> stored
        else -> stored.copy(version = StoredPlaylists.CURRENT_VERSION)
    }

    /** 読めなかったものを隣へ退避する。**上書きで失わせない。** */
    private fun quarantine(raw: String, reason: String) {
        val name = "$fileName.broken"
        storage.write(name, raw)
        Log.warn("PLAYLIST [$fileName を $reason ため $name へ退避した]")
    }

    companion object {

        /** オンラインのプレイリスト。**これまでの置き場をそのまま使う。** */
        const val ONLINE_FILE_NAME = "playlists.json"

        /** オフラインのプレイリスト（docs/adr/0070 決定2）。 */
        const val OFFLINE_FILE_NAME = "playlists-offline.json"
    }
}
