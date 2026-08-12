package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.StreamUrlResolver
import com.mixednuts.nutplayer.remote.StreamUrls

/**
 * 音声の URL を答える（docs/adr/0055）。
 *
 * M3U の書き出しで、`rel_path` を持たない曲の URI 行に使う（docs/08 §2.3）。
 *
 * **接続先は都度読む。** 設定画面から変えられるので、
 * 起動時の値を握ると書き出した M3U が古いサーバを指す。
 */
class DesktopStreamUrlResolver(private val serverBaseUrl: () -> String) : StreamUrlResolver {

    override suspend fun stream(trackId: TrackId, quality: StreamQuality): String =
        StreamUrls.stream(serverBaseUrl(), trackId, quality)
}
