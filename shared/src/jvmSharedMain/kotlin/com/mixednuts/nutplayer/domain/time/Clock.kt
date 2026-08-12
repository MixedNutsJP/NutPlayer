package com.mixednuts.nutplayer.domain.time

/**
 * 現在時刻。**`System.currentTimeMillis()` を直接呼ばない。**
 *
 * プレイリストの `updated_at` は並び順を決める値なので、
 * テストで「作成順に並ぶ」「更新すると先頭に来る」を固定できる必要がある。
 * 実時間に依存すると、同一ミリ秒で作られたときに順序が不定になる。
 */
fun interface Clock {
    fun nowEpochMs(): Long
}
