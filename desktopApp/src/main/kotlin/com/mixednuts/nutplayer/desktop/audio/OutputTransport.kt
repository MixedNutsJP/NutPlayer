package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutputMode

/**
 * 出力の**経路**（docs/adr/0052）。
 *
 * [AudioOutputMode] は経路とビットパーフェクトの入切を1つの enum に畳んでいるが、
 * 画面では**別々のつまみ**として見せたい。共有のまま BP を点けられることが
 * 分かるようにするため（点けても共有モードで動く。機器は占有しない）。
 *
 * 畳んだ形と分けた形の変換をここに閉じる。**画面が `when` を書かないこと**が狙い。
 */
enum class OutputTransport(val label: String) {

    SHARED("共有"),
    EXCLUSIVE("排他"),
    ;

    /**
     * ビットパーフェクトの入切と組み合わせて [AudioOutputMode] にする。
     *
     * **排他に「BP 切」は無い。** 機器を占有して要求どおりの形式でしか開かない以上、
     * そこへ加工を挟む意味が無く、挟むなら占有する意味も無い。
     * 引数は受け取るが、排他では無視する。
     */
    fun modeFor(bitPerfect: Boolean): AudioOutputMode = when (this) {
        SHARED -> if (bitPerfect) AudioOutputMode.SharedBitPerfect else AudioOutputMode.Shared
        EXCLUSIVE -> AudioOutputMode.ExclusiveBitPerfect
    }

    /** BP を切り替えられるか。**排他は常に BP** なので false。 */
    val canToggleBitPerfect: Boolean get() = this == SHARED

    companion object {

        fun of(mode: AudioOutputMode): OutputTransport = when (mode) {
            AudioOutputMode.Shared, AudioOutputMode.SharedBitPerfect -> SHARED
            AudioOutputMode.ExclusiveBitPerfect -> EXCLUSIVE
        }

        /** 経路だけを入れ替える。**BP の入切は持ち越す。** */
        fun toggleTransport(mode: AudioOutputMode): AudioOutputMode =
            when (of(mode)) {
                SHARED -> EXCLUSIVE.modeFor(mode.isBitPerfect)
                EXCLUSIVE -> SHARED.modeFor(mode.isBitPerfect)
            }

        /** BP だけを入れ替える。**経路は持ち越す。** 排他では何も変わらない。 */
        fun toggleBitPerfect(mode: AudioOutputMode): AudioOutputMode =
            of(mode).modeFor(!mode.isBitPerfect)
    }
}
