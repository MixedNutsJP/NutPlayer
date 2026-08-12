package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.model.Track
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * ライブラリのルートからの相対パスで、ローカルのファイルを開く。
 *
 * **サーバに繋ぐまでの実装**（docs/adr/0040）。
 * NAS を直接見る形で、[Track.relativePath]（`シリーズ/アルバム/曲.flac`）を
 * [root] の下から探す。繋いだ後は HTTP(Range) の実装へ差し替える。
 *
 * `AppComponent` の1行を替えるだけで移行できるようにしてある。
 */
class LocalFileAudioSourceFactory(private val root: Path) : AudioSourceFactory {

    override fun open(track: Track): AudioSource? {
        val relative = track.relativePath ?: return null
        val path = root.resolve(relative)
        if (!path.exists()) return null
        return MiniAudioFileSource.open(path)
    }

    companion object {

        /**
         * `-Dnutplayer.music.dir=<path>` で指定する。未指定なら null。
         *
         * **既定値を持たせない。** 適当な場所を既定にすると、
         * 「鳴らない理由が分からない」状態を作る（docs/adr/0022 と同じ考え方）。
         */
        fun fromSystemProperty(): LocalFileAudioSourceFactory? =
            System.getProperty(MUSIC_DIR_PROPERTY)
                ?.let(Path::of)
                ?.takeIf { it.exists() }
                ?.let(::LocalFileAudioSourceFactory)

        const val MUSIC_DIR_PROPERTY = "nutplayer.music.dir"
    }
}
