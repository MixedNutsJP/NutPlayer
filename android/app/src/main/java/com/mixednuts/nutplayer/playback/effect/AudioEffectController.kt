package com.mixednuts.nutplayer.playback.effect

import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig

/**
 * オーディオエフェクトの適用口。**v1 では No-Op のみを置く。**
 *
 * 実装方式は2つあり、どちらを採ってもこのインターフェースの内側に収まる
 * （docs/adr/0009）。決定を先送りしたまま構造だけ先に確保するためのもの。
 *
 * | 方式 | 内容 | トレードオフ |
 * |---|---|---|
 * | A | android.media.audiofx を audioSessionId に接続 | 軽い / 端末依存 |
 * | B | Media3 の AudioProcessor チェーンに自前 DSP を挟む | 端末非依存 / DSP 自作 |
 */
interface AudioEffectController {

    /**
     * ExoPlayer の audioSessionId を受け取る。
     * [android.media.AudioManager.AUDIO_SESSION_ID_GENERATE] や 0 は無効値。
     */
    fun attach(audioSessionId: Int)

    fun apply(config: AudioEffectConfig)

    fun release()
}
