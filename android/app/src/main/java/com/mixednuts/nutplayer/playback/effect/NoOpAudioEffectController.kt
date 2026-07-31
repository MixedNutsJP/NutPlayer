package com.mixednuts.nutplayer.playback.effect

import com.mixednuts.nutplayer.domain.audio.AudioEffectConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v1 の実装。何もしない。
 *
 * 実装を入れるときはこのクラスの代わりを1つ書き、AudioEffectModule の bind を
 * 差し替えるだけでよい。domain・data・他の UI は変更不要。
 */
@Singleton
class NoOpAudioEffectController @Inject constructor() : AudioEffectController {

    override fun attach(audioSessionId: Int) = Unit

    override fun apply(config: AudioEffectConfig) = Unit

    override fun release() = Unit
}
