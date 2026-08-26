package com.mixednuts.nutplayer.desktop.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.playback.PlaybackMode

/**
 * 再生モードの絵柄（docs/adr/0019 / docs/adr/0055 の追記）。
 *
 * **Android 版と同じ絵を出す。** あちらは `Icons.Filled.Repeat` などを使っている。
 *
 * ## なぜ `material-icons-extended` を入れないか
 *
 * **実測で 36MB 増えた**（配布物 129MB → 165MB）。使うのは4つだけで、
 * デスクトップには R8 のような削りが入らないため、丸ごと同梱される。
 * インストーラの大きさは更新のたびに落とす量でもある（docs/adr/0054）。
 *
 * ## パスは手で描かず、本物から取り出した
 *
 * 一時的に依存を足し、`ImageVector` を辿って `PathNode` を SVG の文字列へ
 * 書き戻して抜いた。**目で似せると必ずずれる**（アイコンを起こしたときと同じ理由。
 * docs/adr/0053 決定6）。
 *
 * 出典は Material Symbols（Apache License 2.0）。24dp / viewport 24。
 */
object PlaybackModeIcon {

    fun of(mode: PlaybackMode): ImageVector = when (mode) {
        // 順再生と全曲リピートは同じ絵。**効いているかは色で示す**（Android 版と同じ）。
        PlaybackMode.SEQUENTIAL, PlaybackMode.REPEAT_ALL -> repeat
        PlaybackMode.REPEAT_ONE -> repeatOne
        PlaybackMode.SHUFFLE -> shuffle
        PlaybackMode.SHUFFLE_REPEAT_ALL, PlaybackMode.SHUFFLE_REPEAT_ONE -> shuffleOn
    }

    private const val REPEAT =
        "M7,7h10v3l4,-4l-4,-4v3L5,5v6h2L7,7ZM17,17L7,17v-3l-4,4l4,4v-3h12v-6h-2v4Z"

    private const val REPEAT_ONE =
        "M7,7h10v3l4,-4l-4,-4v3L5,5v6h2L7,7ZM17,17L7,17v-3l-4,4l4,4v-3h12v-6h-2v4Z" +
            "M13,15L13,9h-1l-2,1v1h1.5v4L13,15Z"

    private const val SHUFFLE =
        "M10.59,9.17L5.41,4L4,5.41l5.17,5.17l1.42,-1.41Z" +
            "M14.5,4l2.04,2.04L4,18.59L5.41,20L17.96,7.46L20,9.5L20,4h-5.5Z" +
            "M14.83,13.41l-1.41,1.41l3.13,3.13L14.5,20L20,20v-5.5l-2.04,2.04l-3.13,-3.13Z"

    /**
     * シャッフル + リピート。**角丸の四角を塗り、シャッフルの形を抜く。**
     *
     * ここだけは本物から取り出したのではなく、四角と [SHUFFLE] を**繋いで組んでいる。**
     * そのため塗り方の指定が要る。
     *
     * **`NonZero` のままだと真っ黒（塗り一色）の四角になる。** 外枠と中の矢印が
     * 同じ向きに描かれているため、重なった部分も塗られて抜けない。
     * 2026-08-13 に**緑の四角が出ているという報告で判明した。**
     */
    private const val SHUFFLE_ON =
        "M21,1L3,1c-1.1,0 -2,0.9 -2,2v18c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2L23,3c0,-1.1 -0.9,-2 -2,-2Z" +
            SHUFFLE

    private val repeat: ImageVector by lazy { build("Repeat", REPEAT) }
    private val repeatOne: ImageVector by lazy { build("RepeatOne", REPEAT_ONE) }
    private val shuffle: ImageVector by lazy { build("Shuffle", SHUFFLE) }

    private val shuffleOn: ImageVector by lazy {
        build("ShuffleOn", SHUFFLE_ON, fillType = PathFillType.EvenOdd)
    }

    /** 目で確かめるために外へ出す（`./gradlew :desktopApp:probeIcons`）。 */
    internal val all: List<ImageVector> get() = listOf(repeat, repeatOne, shuffle, shuffleOn)

    /**
     * 文字列から組み立てる。**色はここで決めない**（`tint` で塗る）ので
     * 黒で置いておく。
     */
    private fun build(
        name: String,
        pathData: String,
        fillType: PathFillType = PathFillType.NonZero,
    ): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = SIZE.dp,
            defaultHeight = SIZE.dp,
            viewportWidth = SIZE,
            viewportHeight = SIZE,
        ).apply {
            addPath(
                pathData = PathParser().parsePathString(pathData).toNodes(),
                pathFillType = fillType,
                fill = SolidColor(Color.Black),
            )
        }.build()

    /** Material の 24dp。viewport も同じ。 */
    private const val SIZE = 24f
}
