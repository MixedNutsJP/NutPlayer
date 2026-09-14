package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackMode

/**
 * 再生エンジンへの要求（docs/adr/0040）。
 *
 * UI スレッドから再生スレッドへ渡す唯一の手段。**全フィールド `val` の不変値**なので、
 * 部分構築されたオブジェクトが再生側から見える危険がない
 * （docs/07-audio-dsp.md §9 の `EffectSettings` と同じ考え方）。
 */
sealed interface PlayerCommand {

    data class SetQueue(val tracks: List<Track>, val startIndex: Int) : PlayerCommand

    data object Play : PlayerCommand

    data object Pause : PlayerCommand

    data class SeekTo(val positionMs: Long) : PlayerCommand

    data object SkipToNext : PlayerCommand

    data object SkipToPrevious : PlayerCommand

    /**
     * キューの [index] 曲目へ飛ぶ（docs/adr/0062 決定5）。
     *
     * [index] は `tracks` の添字で、**再生順（`order`）の添字ではない。**
     */
    data class SkipTo(val index: Int) : PlayerCommand

    data class SetMode(val mode: PlaybackMode) : PlayerCommand

    /** 音量を変える（docs/adr/0048）。BP のときは 1.0 へ落として渡される。 */
    data class SetVolume(val volume: PlaybackVolume) : PlayerCommand

    /** 出す機器と方式を変える（docs/adr/0049）。鳴っていれば開き直す。 */
    data class SetOutput(val settings: OutputSettings) : PlayerCommand

    /** 効果を差し替える（docs/adr/0051）。鳴らしたまま係数だけ組み直す。 */
    data class SetEffects(val settings: EffectSettings) : PlayerCommand

    /** キューごと捨てる。ログアウトとアプリ終了で使う。 */
    data object StopAndClear : PlayerCommand

    /** スレッドを畳む。 */
    data object Shutdown : PlayerCommand
}
