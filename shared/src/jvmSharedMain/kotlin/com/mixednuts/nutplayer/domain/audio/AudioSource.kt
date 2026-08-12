package com.mixednuts.nutplayer.domain.audio

/**
 * PCM の出どころ（docs/adr/0034）。
 *
 * いまはローカルのファイルだけだが、後で HTTP(Range) のキャッシュを裏に置いても
 * この契約は変わらない。**デコードの実体はプラットフォーム側**にある
 * （Windows は miniaudio 同梱の dr_flac / dr_mp3）。
 */
interface AudioSource : AutoCloseable {

    val sampleRateHz: Int

    val channelCount: Int

    /** 総フレーム数。分からない音源では 0。 */
    val totalFrames: Long

    /**
     * インターリーブされた 32bit float を読み出す。**読めたフレーム数**を返す。
     * 0 なら終端。
     *
     * @param samples `frameCount * channelCount` 以上の長さを持つこと
     */
    fun read(samples: FloatArray, frameCount: Int): Int

    /**
     * 指定フレームへ移動する。**成功したかを返す。**
     *
     * 長さの分からない音源では失敗しうるので、呼び出し側は false を扱えること。
     * 黙って先頭へ戻すような実装にしない（利用者から見て何が起きたか分からなくなる）。
     */
    fun seekToFrame(frame: Long): Boolean
}
