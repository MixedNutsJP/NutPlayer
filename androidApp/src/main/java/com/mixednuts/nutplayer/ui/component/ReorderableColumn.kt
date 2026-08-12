package com.mixednuts.nutplayer.ui.component

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex

/**
 * ドラッグ&ドロップで並べ替えられる縦リスト。**ライブラリを追加せず自前で実装する。**
 *
 * 上下ボタン方式は 100 曲のプレイリストで実用にならないため採らない。
 *
 * **添字の計算はここに書かない。** [com.mixednuts.nutplayer.domain.playlist.moveItem] に
 * 一本化してあり、確定時に `from` と `to` を渡すだけにしてある。
 * ドラッグ中の見た目（浮き上がりと入れ替え）と、実際の並べ替えを分けるのが要点で、
 * 見た目のためだけの状態が永続層へ漏れない。
 *
 * 長押しで掴むのは、縦スクロールとドラッグを両立させるため。
 * 即座に掴む方式にすると、リストをスクロールしようとして曲が動く。
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    keyOf: (T) -> Any,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    itemContent: @Composable LazyItemScope.(index: Int, item: T, isDragging: Boolean) -> Unit,
) {
    val listState = rememberLazyListState()

    // ドラッグ中だけの見た目の状態。確定するまで外へ出さない。
    var draggingIndex by remember { mutableIntStateOf(NOT_DRAGGING) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LazyColumn(state = listState, modifier = modifier.fillMaxSize()) {
        items(items.size, key = { keyOf(items[it]) }) { index ->
            val isDragging = index == draggingIndex
            Box(
                modifier = Modifier
                    // 掴んでいる行を最前面に出す。そうしないと隣に潜り込む。
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer { translationY = if (isDragging) dragOffsetY else 0f }
                    .pointerInput(items.size, index) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffsetY = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffsetY += amount.y
                            },
                            onDragEnd = {
                                val moved = targetIndexOf(
                                    from = index,
                                    offsetY = dragOffsetY,
                                    rowHeight = rowHeightOf(listState, index),
                                    itemCount = items.size,
                                )
                                draggingIndex = NOT_DRAGGING
                                dragOffsetY = 0f
                                if (moved != index) onMove(index, moved)
                            },
                            onDragCancel = {
                                draggingIndex = NOT_DRAGGING
                                dragOffsetY = 0f
                            },
                        )
                    },
            ) {
                itemContent(index, items[index], isDragging)
            }
        }
    }
}

/**
 * 掴んだ行の高さ。見えていなければ既定値に落とす。
 *
 * 実測値を使うのは、曲名が2行になる行と1行の行が混ざるため。
 * 固定値で割ると長い曲名の並びで移動量がずれる。
 */
private fun rowHeightOf(
    listState: androidx.compose.foundation.lazy.LazyListState,
    index: Int,
): Int {
    val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    return visible?.size?.takeIf { it > 0 } ?: FALLBACK_ROW_HEIGHT_PX
}

/**
 * 動かした距離から移動先を決める。**純粋関数にしてテストできる形にしてある。**
 *
 * 半分を超えたら1つ進む、という丸め方にするのが要点。
 * 切り捨てにすると「1つ下へ動かしたつもりが動かない」という体感になる。
 */
internal fun targetIndexOf(from: Int, offsetY: Float, rowHeight: Int, itemCount: Int): Int {
    if (rowHeight <= 0 || itemCount <= 0) return from
    val shift = Math.round(offsetY / rowHeight)
    return (from + shift).coerceIn(0, itemCount - 1)
}

private const val NOT_DRAGGING = -1

/** 行が画面外にあるときの保険。Material3 の 1行 ListItem の実測に近い値。 */
private const val FALLBACK_ROW_HEIGHT_PX = 180
