package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.Track

/**
 * **この版が鳴らせる形式**（docs/adr/0070 決定10）。
 *
 * ## なぜ `shared` に置かないか
 *
 * **鳴らせるかはプラットフォームで違う。**
 *
 * | | 再生エンジン | AAC |
 * |---|---|---|
 * | Windows | miniaudio | **鳴らない** |
 * | Android | Media3 | **鳴る** |
 *
 * 共通に置くと、Android で鳴るものを「非対応」と言うことになる。
 * だから [AudioSourceFactory][com.mixednuts.nutplayer.domain.audio.AudioSourceFactory] の隣、
 * つまり**再生エンジンを知っている側**が持つ。
 *
 * ## 何を根拠にしているか
 *
 * `native/nutaudio.c` が畳んでいるのは `MA_NO_ENCODING` など5つで、
 * **デコーダは残してある。** miniaudio が既定で持つのは `dr_wav` / `dr_flac` / `dr_mp3`。
 * Vorbis は `#ifdef STB_VORBIS_INCLUDE_STB_VORBIS_H` の内側で、取り込んでいない。
 *
 * **デコーダを増やしたらここも直す。** 直し忘れると、鳴るのに
 * 「非対応フォーマットです」と言い続ける。
 */
object PlayableFormats {

    /** miniaudio が既定で持つデコーダ（`dr_wav` / `dr_flac` / `dr_mp3`）。 */
    private val SUPPORTED: Set<AudioCodec> = setOf(AudioCodec.FLAC, AudioCodec.MP3, AudioCodec.WAV)

    /**
     * 鳴らせるか。
     *
     * **`UNKNOWN` は鳴らせる扱いにする。** サーバから来た曲は
     * 未知の `codec` 文字列でも `UNKNOWN` になるが（`AudioCodec.fromTag`）、
     * サーバは鳴らせるものしか返さない。ここで弾くと**オンラインで曲が消える。**
     * オフラインの未知の拡張子も `UNKNOWN` になるが、そちらは
     * 開けずに `AudioSourceFactory` が null を返すだけで済む。
     */
    fun supports(codec: AudioCodec): Boolean = codec in SUPPORTED || codec == AudioCodec.UNKNOWN

    fun supports(track: Track): Boolean = supports(track.quality.codec)

    /**
     * 鳴らせない曲を押したときに出す文言（2026-12-10 指定）。
     *
     * **形式名を添える。** 「非対応フォーマットです」だけだと、
     * 何が駄目なのか・どう直せばよいのかが分からない。
     */
    fun unsupportedMessage(track: Track): String =
        "非対応フォーマットです（${track.quality.codec.name}）"
}
