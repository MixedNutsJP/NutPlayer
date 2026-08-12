package com.mixednuts.nutplayer.domain.playback

import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.TrackId

/**
 * 曲の音声を取りに行く URL を答える。
 *
 * 組み立てには接続先の設定が要り、その保持はプラットフォーム側の仕事になる
 * （Android は DataStore）。domain にそれを持ち込まないためインターフェースで切る
 * （[com.mixednuts.nutplayer.domain.network.NetworkStateProvider] と同じ形）。
 *
 * **domain が必要とするのはこの1つだけ。** ジャケット URL や
 * 「サーバ変更を再起動なしで反映するための Flow」は UI 側の都合なので、
 * ここには含めない。実装クラスはそれらを別途持つ。
 */
interface StreamUrlResolver {

    /**
     * 音質に既定値を持たせない。呼び出し側が毎回選ぶ。
     *
     * 既定値を置くと、書き出しのように「常に原音であるべき」経路と
     * 再生のように「回線で変わる」経路が、見た目では区別できなくなる。
     */
    suspend fun stream(trackId: TrackId, quality: StreamQuality): String
}
