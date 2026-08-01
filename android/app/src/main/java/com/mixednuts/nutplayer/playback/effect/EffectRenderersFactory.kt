package com.mixednuts.nutplayer.playback.effect

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * EQ / FX の [AudioProcessor] を [DefaultAudioSink] に挿す（docs/adr/0012）。
 *
 * `ExoPlayer.Builder(context, renderersFactory)` の第2引数として渡されるため、
 * `PlaybackService` の組み立ては変わらない。v1 で払っておいた1引数がここで効いている。
 */
@UnstableApi
class EffectRenderersFactory(
    private val context: Context,
    private val effectProcessor: NutEffectAudioProcessor,
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setAudioProcessors(arrayOf<AudioProcessor>(effectProcessor))
        .setEnableFloatOutput(enableFloatOutput)
        .build()
}
