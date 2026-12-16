package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.domain.audio.AudioOutput
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.forOutputMode
import com.mixednuts.nutplayer.dsp.EffectChain
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * デコード → DSP → 出力を**1周ずつ**進める（docs/adr/0034 決定1）。
 *
 * ```
 * AudioSource ──▶ EffectChain ──▶ AudioOutput ──▶ [C のリングバッファ] ──▶ WASAPI
 *          （呼び出し元のスレッド）                  （リアルタイムスレッド）
 * ```
 *
 * **[EffectChain] は Android 版と同じものをそのまま使う。**
 * media3 の器から外して miniaudio の器へ載せ替えただけで、信号処理は1行も変えていない。
 *
 * **自分でループを持たない。** 1周ずつ進める形にしてあるのは、呼び出し元が
 * 周と周の間に停止・シークの要求を挟めるようにするため（[DesktopPlayer]）。
 * 疎通確認（[AudioProbe]）のように黙々と最後まで流すだけなら [runToEnd]。
 */
class AudioPump(
    private val source: AudioSource,
    private val output: AudioOutput,
    private val effects: EffectChain = EffectChain(),
) {
    private val buffer = FloatArray(CHUNK_FRAMES * source.channelCount)

    /**
     * 前周で書き切れなかった残り。位置と長さを1つの不変値で持つ。
     *
     * `var` の代わりに `val` の [AtomicReference] を使う（docs/07 §9 と同じ考え方）。
     */
    private val pending = AtomicReference(Pending.None)

    /**
     * 音源から読めたフレーム数。**デバイスが鳴らしたフレーム数ではない**（docs/adr/0081 決定1）。
     *
     * 鳴り終わりが本物かの検算に使う。[AudioSource.totalFrames] と**同じ単位・同じ時点**で
     * 数えるのが目的なので、[AudioOutput.framesPlayed] と混ぜない。
     * あちらはリングバッファに残っているぶん（最大 `RING_MILLIS`）だけ常に少ない。
     */
    private val readFrames = AtomicLong(0L)

    /** 読み始めてから音源が返したフレーム数の合計。[reset] で 0 へ戻る。 */
    val framesRead: Long get() = readFrames.get()

    /**
     * 効果と出力モードを反映する。曲の切り替わりとレート変更のたびに呼ぶ。
     *
     * BP モードでは [forOutputMode] が全段バイパスへ落とす（docs/adr/0035 決定2）。
     */
    fun configure(settings: EffectSettings, mode: AudioOutputMode) {
        effects.configure(settings.forOutputMode(mode), source.sampleRateHz)
    }

    /**
     * シーク後に呼ぶ。フィルタの記憶を捨てないと、直後にクリックやブーミングが出る。
     *
     * **[framesRead] も 0 へ戻す。** シークした先から数え直さないと、
     * 検算の相手（残りのフレーム数）と食い違う。
     * 呼ぶ側はシークの行き先を控えること（`DesktopPlayer.Engine.readOrigin`）。
     */
    fun reset() {
        effects.reset()
        pending.set(Pending.None)
        readFrames.set(0L)
    }

    /** 1周ぶん進める。 */
    tailrec fun step(): Step {
        val current = pending.get()

        if (current.frames == 0) {
            val read = source.read(buffer, CHUNK_FRAMES)
            if (read <= 0) return Step.EndOfSource
            readFrames.addAndGet(read.toLong())
            effects.process(buffer, read, source.channelCount)
            pending.set(Pending(offset = 0, frames = read))
            return step()
        }

        val accepted = output.write(buffer, current.offset, current.frames)
        if (accepted <= 0) return Step.OutputFull

        pending.set(Pending(offset = current.offset + accepted, frames = current.frames - accepted))
        return Step.Wrote(accepted)
    }

    /**
     * 音源が尽きるまで回す。**周の間に何も挟めない**ので、
     * 停止やシークを受ける必要がある経路では使わない。
     */
    fun runToEnd(): Result {
        val written = drive(0L)

        /*
         * **アンダーランは drain の前に読む。**
         *
         * drain 中はもう書き手がいないので、リングが空になった後のコールバックは
         * 必ず空振りする。それを数えると「供給が追いついていたか」が分からなくなる。
         */
        val underrunsWhileSupplying = output.underrunCount

        output.drain()

        return Result(
            framesWritten = written,
            framesPlayed = output.framesPlayed,
            underrunCount = underrunsWhileSupplying,
        )
    }

    /** 状態を引数で持ち回る。**`var` を使わずにループを書くため**（docs/06 §1.2）。 */
    private tailrec fun drive(written: Long): Long = when (val step = step()) {
        Step.EndOfSource -> written
        Step.OutputFull -> {
            // リングが埋まっている。**空くのを待つ。** 詰めても取りこぼすだけ。
            Thread.sleep(IDLE_WAIT_MS)
            drive(written)
        }

        is Step.Wrote -> drive(written + step.frames)
    }

    sealed interface Step {

        /** 書けた。 */
        data class Wrote(val frames: Int) : Step

        /** リングが満杯。少し待ってから呼び直す。 */
        data object OutputFull : Step

        /** 音源が尽きた。 */
        data object EndOfSource : Step
    }

    /** 流し終えたときの結果。**[underrunCount] が 0 でないなら音が途切れている。** */
    data class Result(
        val framesWritten: Long,
        val framesPlayed: Long,
        val underrunCount: Long,
    )

    private data class Pending(val offset: Int, val frames: Int) {
        companion object {
            val None = Pending(offset = 0, frames = 0)
        }
    }

    companion object {

        /** 1周で扱うフレーム数。44.1kHz で約 23ms。 */
        const val CHUNK_FRAMES = 1024

        const val IDLE_WAIT_MS = 5L
    }
}
