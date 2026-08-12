package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.data.DesktopSettingsStore

/**
 * 音声キャッシュ上限の選択肢（docs/adr/0046）。
 *
 * **自由入力にしない。** 桁を1つ間違えるとディスクを食い潰す。
 * 選択肢を並べれば、そもそも不正な値を作れない（Android 版と同じ考え方。→ docs/adr/0030）。
 *
 * 刻みが Android（1/2/4/8GB）より大きいのは、**ハイレゾ1曲が 80MB** あるため。
 * 2GB では 25 曲しか置けず、アルバム1枚も入り切らないことがある。
 */
val CACHE_LIMIT_CHOICES: List<Long> = listOf(2L, 4L, 8L, 16L, 32L, 64L).map { it * GIB }

const val GIB: Long = 1024L * 1024 * 1024

/** 既定値かどうか。印は定数から導く。**変えたときに書き換え漏れが出ない。** */
fun isDefaultCacheLimit(bytes: Long): Boolean =
    bytes == DesktopSettingsStore.DEFAULT_AUDIO_CACHE_LIMIT_BYTES
