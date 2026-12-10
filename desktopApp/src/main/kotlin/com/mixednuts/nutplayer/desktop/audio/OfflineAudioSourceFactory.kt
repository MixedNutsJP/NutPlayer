package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.model.Track
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * 手元のファイルを開く（docs/adr/0070）。
 *
 * **暗号化もキャッシュも要らない。** 音源はもともと手元にあり、
 * 落としてくるものではない（docs/adr/0069 が守るのはサーバから落とした複製）。
 * だから `MiniAudioFileSource` でファイルを直接開ける。
 *
 * `LocalFileAudioSourceFactory`（ADR-0040 の、サーバに繋ぐまでの実装）と
 * 中身はほぼ同じだが、**鳴らせない形式を手前で弾く**点が違う（決定10）。
 * 弾かないと、miniaudio が開けずに null を返し、
 * 「鳴らない理由が分からない」状態になる。
 */
class OfflineAudioSourceFactory(private val root: Path) : AudioSourceFactory {

    override fun open(track: Track): AudioSource? {
        // **鳴らせない形式は手前で断る**（docs/adr/0070 決定10）。
        if (!PlayableFormats.supports(track)) return null

        val relative = track.relativePath ?: return null
        val path = root.resolve(relative)
        if (!path.exists()) return null

        return MiniAudioFileSource.open(path)
    }
}
