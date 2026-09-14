package com.mixednuts.nutplayer.desktop.image

/**
 * 取ったジャケットを覚えておく枠（docs/adr/0062 決定6）。
 *
 * **枚数で上限を置く。** バイト数で測る方が正確だが、復号後の大きさは
 * 復号してみるまで分からず、測るためだけに `ImageBitmap` の中身へ触ることになる。
 * 1枚は 512px の JPEG 由来なので、枚数で抑えれば見当は付く。
 *
 * 中身の型を決めていないのは**skiko を起こさずに検査できるようにする**ため。
 * `ImageBitmap` を直に持つと、この入れ替えの規則を確かめるだけで
 * 画像まわりのネイティブライブラリが要る。
 *
 * **スレッド安全ではない。** 呼ぶ側（[CoverLoader]）が1つの錠の中で使う。
 */
class CoverMemory<T>(private val capacity: Int) {

    init {
        require(capacity > 0) { "capacity must be positive but was $capacity" }
    }

    /**
     * 入れた順を保つ地図。
     *
     * `LinkedHashMap` の `accessOrder` は使わない。
     * **参照しただけで順番が変わると、読み出しが書き換えになる**（`get` が変更操作になる）。
     * 押し出しの規則は「入れた順に捨てる」で足りる。
     */
    private val entries = LinkedHashMap<CoverKey, T>()

    val size: Int get() = entries.size

    operator fun get(key: CoverKey): T? = entries[key]

    fun put(key: CoverKey, value: T) {
        entries[key] = value
        while (entries.size > capacity) {
            val oldest = entries.keys.firstOrNull() ?: return
            entries.remove(oldest)
        }
    }
}
