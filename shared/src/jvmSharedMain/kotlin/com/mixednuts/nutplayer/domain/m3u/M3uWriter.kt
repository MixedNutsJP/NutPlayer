package com.mixednuts.nutplayer.domain.m3u

import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.Track
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * M3U を書く。**Android に依存しない**ので往復をユニットテストで固定できる。
 *
 * 書式は docs/08-playlist-and-m3u.md §2。
 * `#NUTPLAYER:` は本アプリの拡張で、他アプリは `#` 始まりの未知の行として読み飛ばす。
 */
class M3uWriter @Inject constructor() {

    /**
     * [streamUrlOf] は `rel_path` が無い曲の代替。
     *
     * サーバが `rel_path` を返す前でも往復が成立するようにしてある
     * （URI 行がストリーム URL になるだけで、復元は `#NUTPLAYER:` が担う）。
     */
    fun write(playlist: Playlist, streamUrlOf: (Track) -> String): String {
        val body = playlist.entries.joinToString(separator = "") { entry ->
            val track = entry.track
            if (track == null) {
                // ライブラリで解決できない曲。**書き出しから落とさない。**
                // 落とすと、退避したファイルから曲が黙って減る。
                unresolvedLines(entry.titleSnapshot, entry.trackId.value)
            } else {
                trackLines(track, streamUrlOf(track))
            }
        }
        return HEADER + LINE_BREAK + body
    }

    private fun trackLines(track: Track, streamUrl: String): String = buildString {
        append(EXTINF_PREFIX)
        append(track.durationSeconds.roundToInt())
        append(',')
        append(displayNameOf(track))
        append(LINE_BREAK)

        append(NUTPLAYER_PREFIX)
        append("id=").append(track.id.value)
        append(",album_id=").append(track.albumId.value)
        append(LINE_BREAK)

        // rel_path があれば他アプリでも意味のある行になる。無ければストリーム URL。
        append(track.relativePath ?: streamUrl)
        append(LINE_BREAK)
    }

    /**
     * 解決できなかった曲。**`id` だけは残す。**
     * ライブラリが復旧した後に読み直せば、段1の照合で戻ってくる。
     */
    private fun unresolvedLines(title: String, trackId: Long): String = buildString {
        append(EXTINF_PREFIX).append(UNKNOWN_DURATION).append(',').append(title)
        append(LINE_BREAK)
        append(NUTPLAYER_PREFIX).append("id=").append(trackId)
        append(LINE_BREAK)
        append(UNRESOLVED_URI_PREFIX).append(trackId)
        append(LINE_BREAK)
    }

    /** `artist - title`。M3U の慣習に合わせる。 */
    private fun displayNameOf(track: Track): String {
        val artist = track.artist.ifBlank { track.albumArtist.value }
        return if (artist.isBlank()) track.title else "$artist - ${track.title}"
    }

    private companion object {
        const val HEADER = "#EXTM3U"

        /**
         * 書き出しは LF に統一する。BOM 付き UTF-8 と合わせて FiiO が読める形
         * （docs/08 §3）。CRLF にしても読めるが、揃えておく方が差分を追いやすい。
         */
        const val LINE_BREAK = "\n"

        const val EXTINF_PREFIX = "#EXTINF:"
        const val NUTPLAYER_PREFIX = "#NUTPLAYER:"

        /** 長さ不明を表す M3U の慣習値。 */
        const val UNKNOWN_DURATION = -1

        /**
         * 解決できない曲の URI。**実在しないスキームにする。**
         * 相対パスを書くと、他アプリが存在しないファイルを探して警告を出す。
         */
        const val UNRESOLVED_URI_PREFIX = "nutplayer:unresolved/"
    }
}
