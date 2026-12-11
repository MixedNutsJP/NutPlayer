package com.mixednuts.nutplayer.desktop.openfile

import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.desktop.audio.MiniAudioFileSource
import com.mixednuts.nutplayer.desktop.audio.PlayableFormats
import com.mixednuts.nutplayer.local.OneOffTrack
import com.mixednuts.nutplayer.local.OneOffTrackFactory
import com.mixednuts.nutplayer.local.PathAudioFileRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

/**
 * 外から開かれた1曲を鳴らす（docs/adr/0079 決定1・2・4）。
 *
 * **ライブラリに触らない。** 走査も索引も出所の選択もそのまま。
 * 一覧にも出さない（決定3）ので、**既存ツリーへの影響が構造的にゼロ。**
 *
 * ## Android 側とは作りが違う
 *
 * あちらは「抱える」と「鳴らす」を分けた（Dagger の循環を断つため）。
 * **こちらは手で繋ぐので循環しない**ので1つに収めている。
 */
class OpenFilePlayer(
    /**
     * 再生の指示先。**遅らせて受ける。**
     *
     * `DesktopPlayer` は `wrap` した工場を受け取るので、
     * **先に作ると循環する。** 組み立ての中では
     * `AuthApi` を `{ authApi }` で渡しているのと同じ形（docs/adr/0008）。
     */
    private val controller: () -> PlaybackController,
    private val factory: OneOffTrackFactory = OneOffTrackFactory(),
    /**
     * 単発を開く手。**差し替えられるようにしてある。**
     *
     * [MiniAudioFileSource] を直に呼ぶと、静的初期化が `nutaudio.dll` を要求するので
     * **[wrap] の分岐を試験で縛れない**（2026-12-11 に `ExceptionInInitializerError` で踏んだ）。
     * 既定は実物なので、動く側の振る舞いは変わらない。
     */
    private val openOneOff: (Path) -> AudioSource? = { MiniAudioFileSource.open(it) },
) {
    private val _current = MutableStateFlow<OneOffTrack?>(null)

    /** いま抱えている単発。**無ければ null。** */
    val current: StateFlow<OneOffTrack?> = _current.asStateFlow()

    /** 鳴らせなかった理由。**黙って何も起きないのが一番悪い**（決定9）。 */
    private val _notice = MutableStateFlow<String?>(null)

    val notice: StateFlow<String?> = _notice.asStateFlow()

    /**
     * 開いて鳴らす。**キューを差し替える**（決定2）。
     *
     * ```
     * 聞いていたキュー: [A1][A2][A3]
     *   ↓ 外から X.flac を開く
     * 新しいキュー:     [X]
     * ```
     *
     * **鳴らせない形式は手前で断る**（決定9）。
     * Windows は miniaudio なので FLAC / MP3 / WAV だけ。
     * 弾かないと miniaudio が開けずに null を返し、
     * **「鳴らない理由が分からない」状態になる**（docs/adr/0070 決定10 と同じ）。
     */
    suspend fun open(path: Path) {
        if (!path.exists() || !path.isRegularFile()) {
            _notice.value = "ファイルが見つかりません: ${path.fileName}"
            return
        }

        val oneOff = runCatching {
            factory.create(PathAudioFileRef(path), path.toAbsolutePath().toString())
        }.getOrNull() ?: run {
            _notice.value = "音源を読み取れません: ${path.fileName}"
            return
        }

        if (!PlayableFormats.supports(oneOff.track)) {
            _notice.value = "非対応フォーマットです: ${path.fileName}"
            return
        }

        _notice.value = null
        _current.value = oneOff
        controller().setQueue(listOf(oneOff.track), startIndex = 0)
        controller().play()
    }

    fun dismissNotice() {
        _notice.value = null
    }

    /**
     * 再生エンジンへ渡す工場を1枚被せる（決定4）。
     *
     * **単発なら絶対パスで開き、それ以外は [next] へ回す。**
     * `OfflineAudioSourceFactory` は根からの相対パスで解決するので、
     * 後に回すと**根の下に無い単発を解決しようとして失敗する。**
     */
    fun wrap(next: AudioSourceFactory): AudioSourceFactory = object : AudioSourceFactory {
        override fun open(track: Track): AudioSource? {
            val oneOff = _current.value
            if (oneOff != null && oneOff.track.id == track.id) {
                return openOneOff(Path.of(oneOff.location))
            }
            return next.open(track)
        }
    }
}
