package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import kotlinx.coroutines.flow.StateFlow

/**
 * アプリ内の音量（docs/adr/0048）。
 *
 * **`PlaybackController` には足さない。** あれは Android 版と共有している契約で、
 * あちらは端末の音量（ハードウェアキー）に任せており、アプリ内の音量を持たない。
 * 共有の契約へ足すと、使わない実装を Android 側に書かせることになる。
 *
 * デスクトップにはハードウェアキーが無く、OS のミキサーまで行くのは遠い。
 * **アプリ内に持つのはデスクトップ固有の事情**なので、ここに閉じる。
 */
interface VolumeControl {

    val volume: StateFlow<PlaybackVolume>

    /**
     * いま音量を変えられるか。
     *
     * **ビットパーフェクトのときは変えられない**（docs/adr/0035 決定2）。
     * つまみは出したまま無効にする。消すと「なぜ無いのか」が分からない。
     */
    val isAdjustable: StateFlow<Boolean>

    fun setVolume(volume: PlaybackVolume)
}
