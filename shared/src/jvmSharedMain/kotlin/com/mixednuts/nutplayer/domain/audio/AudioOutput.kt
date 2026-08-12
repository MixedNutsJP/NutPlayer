package com.mixednuts.nutplayer.domain.audio

/**
 * PCM を実際の機器へ流す口（docs/adr/0034 決定2）。
 *
 * 実装はプラットフォームごとに違う。
 * Windows は miniaudio 経由の WASAPI、Android は Media3 の `AudioSink`。
 *
 * **契約をインターフェースにしてあるのは、Windows 側で実装を差し替える余地を
 * 残すため。** miniaudio が WASAPI の細かい制御（`AUDCLNT_STREAMOPTIONS_RAW` 等、
 * docs/adr/0035）を公開していない場合、ここだけを自前の実装に替えられる。
 *
 * ## 使い方
 *
 * [write] は**書けた分だけ**を返す。埋まっていれば要求より少ない。
 * 呼び出し側は残りを持って呼び直す。ここでブロックしない設計にしてあるのは、
 * デコード側が待ちに入ると停止・シークの応答が鈍るため。
 */
interface AudioOutput : AutoCloseable {

    /** 実際に開かれた形式。要求と一致するとは限らない（共有モードでは特に）。 */
    val sampleRateHz: Int

    val channelCount: Int

    /** 開いた機器の名前。利用者に見せる用。 */
    val deviceName: String

    /** いま書き込めるフレーム数。 */
    val writableFrames: Int

    /**
     * 書いたがまだ鳴っていないフレーム数。
     *
     * **曲を繋ぐときに要る。** 溜まりを捨てずに次の曲を書き足すと、
     * 新しい曲が実際に鳴り出すのはこのフレーム数だけ後になるので、
     * 再生位置の起点をその分ずらす必要がある（docs/adr/0044）。
     */
    val pendingFrames: Int

    /** いま掛かっている音量。 */
    val volume: PlaybackVolume

    /**
     * 音量を変える（docs/adr/0048）。
     *
     * **書き込んだ標本ではなく、出す直前に掛ける。** 書き込む側で掛けると、
     * すでにバッファへ積んだぶんに効かず、変えてから音が変わるまで遅れる。
     *
     * `var` にしないのは規約（docs/06-coding-standards.md §1）。
     */
    fun setVolume(volume: PlaybackVolume)

    /** 再生済みフレーム数。進捗の目安であり、厳密な同期はしていない。 */
    val framesPlayed: Long

    /**
     * バッファが空になって無音を出した回数。
     *
     * **0 でないなら音が途切れている。** 供給が追いついているかの唯一の手掛かりなので、
     * 実装は必ず数える。
     */
    val underrunCount: Long

    /**
     * インターリーブされた 32bit float を書き込む。**書けたフレーム数**を返す。
     *
     * [offsetFrames] を取るのは、**書き切れなかった残りを写し直さずに済ませる**ため。
     * 部分書き込みは常態なので、ここで配列を作り直すと1周ごとにゴミが出る。
     *
     * @param samples `(offsetFrames + frameCount) * channelCount` 以上の長さを持つこと
     */
    fun write(samples: FloatArray, offsetFrames: Int, frameCount: Int): Int

    /**
     * 書き込みを終えたことを伝え、**溜まっているぶんを鳴らし切る**まで待つ。
     *
     * これを呼ばずに [close] すると、バッファに残っている末尾が切れる。
     * 実装が先詰めを持つ場合、**短い音源はここを呼ぶまで鳴り始めない**こともある。
     */
    fun drain()

    /**
     * 溜まっているものを捨てる。**シークと停止で使う。**
     *
     * 捨てないと、シーク直後にシーク前の音がバッファぶん流れる。
     * デバイスは開いたままにする。
     */
    fun flush()
}
