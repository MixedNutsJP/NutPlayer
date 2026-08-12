package com.mixednuts.nutplayer.domain.audio

import com.mixednuts.nutplayer.domain.model.Track

/**
 * 曲から [AudioSource] を起こす（docs/adr/0040）。
 *
 * **ここがプラットフォームと供給元の分かれ目。**
 * Windows のいまはローカルのファイルを開くが、サーバに繋いだ後は
 * HTTP(Range) のキャッシュを裏に置いた実装へ差し替わる。
 * 再生エンジンはどちらかを知らない。
 */
interface AudioSourceFactory {

    /**
     * 開けなければ null。**例外を投げない。**
     *
     * 1曲開けないことは通常運転の範囲（ファイルが無い・形式が違う・権限が無い）で、
     * 再生エンジンは次の曲へ進めばよい。例外にすると呼び出し側が必ず捕まえることになる。
     */
    fun open(track: Track): AudioSource?
}
