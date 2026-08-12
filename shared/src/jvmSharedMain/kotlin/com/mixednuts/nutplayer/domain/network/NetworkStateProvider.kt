package com.mixednuts.nutplayer.domain.network

/**
 * 現在の接続が従量課金かどうかを答える。
 *
 * domain に `android` を持ち込まないためにインターフェースで切る
 * （`DocumentGateway` と同じ形）。実装は `data/network`。
 */
interface NetworkStateProvider {

    /**
     * 従量課金の回線につながっているか。
     *
     * **判定できないときは `false`（非従量）を返す。** これは実質「圏外」であり、
     * どちらに倒しても要求自体が失敗する。判断がつかないときは
     * docs/adr/0002 の原則どおり音質側に倒す。
     */
    fun isMetered(): Boolean
}
