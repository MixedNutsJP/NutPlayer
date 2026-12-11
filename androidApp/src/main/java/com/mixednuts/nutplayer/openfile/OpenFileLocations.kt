package com.mixednuts.nutplayer.openfile

import com.mixednuts.nutplayer.local.OneOffTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 外から開かれた1曲を抱える（docs/adr/0079 決定1・4）。
 *
 * **持つだけ。** 再生も組み立てもしない。
 * `LocalTrackUris` と同じ性質で、[com.mixednuts.nutplayer.playback.MediaItemFactory] が
 * 宛先を引くために見る。
 *
 * ## **依存を持たないことに意味がある**
 *
 * 当初 `OpenFilePlayer` に抱えさせたが、Dagger が循環を検出した。
 *
 * ```
 * MediaItemFactory → OpenFilePlayer → PlaybackController → MediaItemFactory
 * ```
 *
 * `Provider` で遅らせれば通るが、**循環そのものは残る。**
 * 「抱える」と「鳴らす」を分けると**構造として消える** —
 * こちらは何にも依存せず、鳴らす側だけが両方を見る。
 *
 * ## 保持するのは1曲だけ
 *
 * 次に開かれたら置き換わる。**どこにも書かない**ので、
 * アプリを終われば消える（決定1）。
 */
@Singleton
class OpenFileLocations @Inject constructor() {

    private val _current = MutableStateFlow<OneOffTrack?>(null)

    /** いま抱えている単発。**無ければ null。** */
    val current: StateFlow<OneOffTrack?> = _current.asStateFlow()

    fun replaceWith(oneOff: OneOffTrack) {
        _current.value = oneOff
    }

    /**
     * 単発の宛先。**ライブラリの曲なら null**（呼ぶ側が次の手を見る）。
     *
     * **`MediaItemFactory` はこれを `LocalTrackUris` より先に見る**（決定4）。
     * あちらは根からの相対パスで組み直すので、後に回すと
     * 根の下に無い単発を組み立てようとして失敗する。
     */
    fun locationOf(trackId: Long): String? =
        _current.value?.takeIf { it.track.id.value == trackId }?.location
}
