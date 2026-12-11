package com.mixednuts.nutplayer.openfile

import android.content.ContentResolver
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.local.OneOffTrack
import com.mixednuts.nutplayer.local.OneOffTrackFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 外から開かれた1曲を鳴らす（docs/adr/0079 決定1・2・5）。
 *
 * **ライブラリに触らない。** 走査も索引も出所の選択もそのまま。
 * 一覧にも出さない（決定3）ので、**既存ツリーへの影響が構造的にゼロ。**
 *
 * ## 保持するのは1曲だけ
 *
 * 次に開かれたら置き換わる。**どこにも書かない**ので、
 * アプリを終われば消える。
 *
 * 抱えるのは [OpenFileLocations]。**こちらは鳴らすだけ。**
 * 分けてあるのは Dagger の循環を断つため（あちらの KDoc）。
 */
@Singleton
class OpenFilePlayer @Inject constructor(
    private val resolver: ContentResolver,
    private val controller: PlaybackController,
    /**
     * 抱える側（docs/adr/0079 決定4）。
     *
     * **分けてあるのは循環を断つため。** `MediaItemFactory` はあちらだけを見る。
     * ここが抱えると `MediaItemFactory → ここ → PlaybackController →
     * MediaItemFactory` で Dagger が循環を検出する。
     */
    private val locations: OpenFileLocations,
) : OpenFilePlayback {
    private val factory = OneOffTrackFactory()

    /** いま抱えている単発。**無ければ null。** */
    val current: StateFlow<OneOffTrack?> get() = locations.current

    override fun hasOpened(): Boolean = locations.current.value != null

    /**
     * 開いて鳴らす。**キューを差し替える**（決定2）。
     *
     * ```
     * 聞いていたキュー: [A1][A2][A3]
     *   ↓ 外から X.flac を開く
     * 新しいキュー:     [X]
     * ```
     *
     * **聞いていたものは失われる。** 復帰の手立ては用意しない
     * （決定2。`insert` の口を足すと「その場でのみ」から外れる）。
     *
     * **鳴らせるかの判定をしない。** Media3 が開けなければ
     * `PlaybackService` の失敗として画面に出る（決定9）。
     * Android は FLAC / MP3 / WAV / AAC / Ogg / Opus が鳴るので、
     * 手前で弾くと**鳴るものを断ることになる。**
     */
    override suspend fun open(uriString: String) {
        /*
         * **タグ読みは IO。** `ContentResolver` でストリームを開き、
         * 先頭を読む。主スレッドで走らせない。
         */
        val oneOff = withContext(Dispatchers.IO) {
            runCatching {
                factory.create(ContentAudioFileRef(resolver, uriString), uriString)
            }.getOrNull()
        } ?: return

        locations.replaceWith(oneOff)
        controller.setQueue(listOf(oneOff.track), startIndex = 0)
        controller.play()
    }
}
