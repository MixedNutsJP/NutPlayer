package com.mixednuts.nutplayer.dsp

/**
 * 櫛形フィルタ1本（Schroeder 型の残響の素）。
 *
 * ```
 * y(n) = x(n−D) ;  バッファへ書くのは x(n) + fb·y(n)
 * ```
 *
 * 同じ遅延長を並べると周期が重なって**金属的な響き**になるので、
 * 使う側が互いに素に近い値を選ぶ（docs/07-audio-dsp.md §7.7）。
 */
class CombFilter(maxDelayMillis: Double, channelCount: Int) {

    private val delay = MultiChannelDelay(maxDelayMillis, channelCount)

    fun clear() = delay.clear()

    fun covers(channel: Int): Boolean = delay.covers(channel)

    fun process(sample: Float, channel: Int, delaySamples: Double, feedback: Float): Float {
        val delayed = delay.read(channel, delaySamples)
        delay.write(channel, sample + feedback * delayed)
        return delayed
    }
}

/**
 * 全域通過フィルタ1本。
 *
 * 振幅は変えずに位相だけを散らす。櫛形の後ろに置いて**響きの粒を細かくする。**
 * これが無いと、櫛形だけでは反射がはっきり数えられて残響に聞こえない。
 *
 * ```
 * y(n) = −g·x(n) + x(n−D) + g·y(n−D)
 * ```
 */
class AllPassFilter(maxDelayMillis: Double, channelCount: Int) {

    private val delay = MultiChannelDelay(maxDelayMillis, channelCount)

    fun clear() = delay.clear()

    fun process(sample: Float, channel: Int, delaySamples: Double, gain: Float): Float {
        val delayed = delay.read(channel, delaySamples)
        val written = sample + gain * delayed
        delay.write(channel, written)
        return delayed - gain * written
    }
}

/**
 * Schroeder 型の残響（docs/07-audio-dsp.md §7.7・§7.8、docs/adr/0071 決定1）。
 *
 * 櫛形4本を並列に足し、全域通過2本を直列に通す。
 *
 * ## REVERB と REVERB EX の違いは「立体かどうか」
 *
 * **長さや量の違いではない**（2026-12-10 聞き取り）。
 *
 * | | 左右 | 初期反射 |
 * |---|---|---|
 * | REVERB | **同じ遅延長** | 左右同じ |
 * | REVERB EX | **別々の遅延長**（相関を切る） | 片側を遅らせて少し落とす |
 *
 * 相関を切るだけで音像は頭の外へ出る。**HRTF は使わない**ので、
 * スピーカーで聴いても破綻しない。
 *
 * > **IIDX の中身に確証はない。** GARGLE（§7.5）と同じく聴感からの近似。
 */
class Reverberator(private val stereoDecorrelated: Boolean) {

    private val combs = Array(COMB_COUNT) {
        CombFilter(MAX_COMB_MS, EffectFormat.DELAY_MAX_CHANNELS)
    }

    private val allPasses = Array(ALL_PASS_COUNT) {
        AllPassFilter(MAX_ALL_PASS_MS, EffectFormat.DELAY_MAX_CHANNELS)
    }

    /** 初期反射の左右差（REVERB EX だけ）。片側をわずかに遅らせる。 */
    private val preDelay = MultiChannelDelay(MAX_PRE_DELAY_MS, EffectFormat.DELAY_MAX_CHANNELS)

    fun clear() {
        combs.forEach(CombFilter::clear)
        allPasses.forEach(AllPassFilter::clear)
        preDelay.clear()
    }

    /** このチャンネルを扱えるか。扱えなければ呼び出し側が素通しにする。 */
    fun covers(channel: Int): Boolean = combs[0].covers(channel)

    /**
     * 残響成分（wet）だけを返す。**混ぜるのは呼び出し側。**
     *
     * [perMs] は 1 ms あたりのサンプル数。レートが変わっても
     * 遅延線を作り直さずに済むよう、長さは呼ぶたびに換算する（docs/06 §7.2）。
     */
    fun process(sample: Float, channel: Int, perMs: Double, feedback: Float): Float {
        if (!covers(channel)) return 0f

        val shifted = applyPreDelay(sample, channel, perMs)
        val summed = sumCombs(shifted, channel, perMs, feedback, index = 0, accumulator = 0f)
        return diffuse(summed / COMB_COUNT, channel, perMs, index = 0)
    }

    /**
     * 右チャンネルだけ少し遅らせて少し落とす（REVERB EX のみ）。
     *
     * **頭の幅ぶんの到達差**を作る。両耳に同じものが同時に届くと、
     * 音像は頭の中に留まる。
     */
    private fun applyPreDelay(sample: Float, channel: Int, perMs: Double): Float {
        if (!stereoDecorrelated || channel == 0) return sample

        preDelay.write(channel, sample)
        return preDelay.read(channel, PRE_DELAY_MS * perMs) * PRE_DELAY_GAIN
    }

    /** **状態を引数で持ち回る**（docs/06-coding-standards.md §1.2）。 */
    private tailrec fun sumCombs(
        sample: Float,
        channel: Int,
        perMs: Double,
        feedback: Float,
        index: Int,
        accumulator: Float,
    ): Float {
        if (index >= COMB_COUNT) return accumulator

        val lengths = if (stereoDecorrelated && channel == 1) COMB_MS_RIGHT else COMB_MS_LEFT
        val wet = combs[index].process(sample, channel, lengths[index] * perMs, feedback)
        return sumCombs(sample, channel, perMs, feedback, index + 1, accumulator + wet)
    }

    private tailrec fun diffuse(sample: Float, channel: Int, perMs: Double, index: Int): Float {
        if (index >= ALL_PASS_COUNT) return sample

        val diffused = allPasses[index].process(sample, channel, ALL_PASS_MS[index] * perMs, ALL_PASS_GAIN)
        return diffuse(diffused, channel, perMs, index + 1)
    }

    private companion object {

        const val COMB_COUNT = 4
        const val ALL_PASS_COUNT = 2

        /**
         * 櫛形の遅延長（ms）。**互いに素に近い値**にする。
         * 周期が重なると金属的な響きになる（docs/07 §7.7）。
         */
        val COMB_MS_LEFT = doubleArrayOf(29.7, 37.1, 41.1, 43.7)

        /** REVERB EX の右。左と**違う値**にすることで相関を切る（docs/07 §7.8）。 */
        val COMB_MS_RIGHT = doubleArrayOf(31.3, 35.9, 39.7, 45.3)

        val ALL_PASS_MS = doubleArrayOf(5.0, 1.7)
        const val ALL_PASS_GAIN = 0.7f

        /** 初期反射の左右差。頭の幅ぶんの到達差（docs/07 §7.8）。 */
        const val PRE_DELAY_MS = 0.6
        const val PRE_DELAY_GAIN = 0.8f

        /** 最長の櫛形より少し長く取る。 */
        const val MAX_COMB_MS = 50.0
        const val MAX_ALL_PASS_MS = 8.0
        const val MAX_PRE_DELAY_MS = 2.0
    }
}

/**
 * ECHO（docs/07-audio-dsp.md §7.6、docs/adr/0071 決定1）。
 *
 * 単純な遅延と戻り。**遅延量は深さで変えない。**
 * 変えると深さを動かすたびにテンポが変わって聞こえ、
 * つまみの意味が「量」から「別物」へすり替わる。
 */
class EchoUnit {

    private val delay = MultiChannelDelay(MAX_DELAY_MS, EffectFormat.DELAY_MAX_CHANNELS)

    fun clear() = delay.clear()

    fun covers(channel: Int): Boolean = delay.covers(channel)

    /** 遅れて返ってくる成分（wet）だけを返す。**混ぜるのは呼び出し側。** */
    fun process(sample: Float, channel: Int, perMs: Double, feedback: Float): Float {
        if (!covers(channel)) return 0f

        val delayed = delay.read(channel, DELAY_MS * perMs)
        delay.write(channel, sample + feedback * delayed)
        return delayed
    }

    private companion object {

        /**
         * 付点8分 ≒ 160 BPM。**曲の BPM を知らないので固定にする。**
         * タグから拾う手もあるが、入っていない曲が大半で、
         * 曲ごとに遅延が変わると「壊れている」と見分けが付かない。
         */
        const val DELAY_MS = 375.0

        /** 戻りが十分減衰する長さ。 */
        const val MAX_DELAY_MS = 1_500.0
    }
}
