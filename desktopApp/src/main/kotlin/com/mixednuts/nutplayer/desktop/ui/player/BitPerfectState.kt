package com.mixednuts.nutplayer.desktop.ui.player

import com.mixednuts.nutplayer.desktop.audio.BitPerfectVerdict

/** 再生バーのつまみの見え方。 */
enum class BadgeTone {

    /** 選ばれていない。 */
    OFF,

    /** 選ばれていて、そのとおりになっている。 */
    ON,

    /** 選ばれているが、**そのとおりになっているとは言えない**。 */
    UNCERTAIN,
}

/**
 * ビットパーフェクトのつまみの状態（docs/adr/0052 決定4 の追記）。
 *
 * **「頼んだこと」と「そうなっていること」は別**なので、1つの点灯で兼ねない。
 * 兼ねていたときは、**何も鳴らしていないと BP を点けていても消灯**していた。
 * 成立を確かめる材料（`OutputStatus`）が再生中にしか無いためで、
 * つまみが効いていないように見えていた（実際には効いていて、次に開くときに反映される）。
 *
 * 消灯は「切っている」だけを意味する。**点いていないこと＝OFF、と読めること**が要件。
 */
enum class BitPerfectState(val label: String, val tone: BadgeTone) {

    /** 切っている。 */
    OFF("Bit P", BadgeTone.OFF),

    /** 点けているが、まだ鳴らしていないので**確かめようがない**。 */
    UNVERIFIED("Bit P", BadgeTone.UNCERTAIN),

    /** 点けていて、機器まで届いていることを確かめた。 */
    ACHIEVED("Bit P", BadgeTone.ON),

    /** 点けているが、**成立していない**。理由は書式の表示に添える。 */
    BLOCKED("Bit P?", BadgeTone.UNCERTAIN),
    ;

    companion object {

        /**
         * [verdict] が null なら**判定の材料が無い**（何も鳴らしていない、
         * あるいは曲の形式が分からない）。**成立とも不成立とも言わない。**
         */
        fun of(requested: Boolean, verdict: BitPerfectVerdict?): BitPerfectState = when {
            !requested -> OFF
            verdict == null -> UNVERIFIED
            verdict is BitPerfectVerdict.Achieved -> ACHIEVED
            else -> BLOCKED
        }
    }
}
