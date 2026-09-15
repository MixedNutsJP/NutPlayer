package com.mixednuts.nutplayer.ui.screen.player

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/**
 * 再生画面のジェスチャ（docs/adr/0067）。
 *
 * ```
 * ジャケットを上へ払う  → キューが出る
 * キューを下へ引く      → ミニプレイヤーまで畳む
 * ```
 *
 * **この画面には元々ジェスチャが1つも無かった。** 右スワイプはミニプレイヤーの
 * 片付け（ADR-0023）、左右はライブラリのタブ移動（ADR-0032）に使われているが、
 * どちらも別の画面なのでぶつからない。
 */

/** 上へ払ったと見なす距離。これ未満はタップの揺れとして捨てる。 */
private val SWIPE_UP_THRESHOLD = 48.dp

/** 先頭から下へ引ききったと見なす距離。 */
private val PULL_DOWN_THRESHOLD = 96.dp

/**
 * 上へ払うと [onSwipeUp] を呼ぶ（docs/adr/0067 決定1）。
 *
 * **離したときに判定する。** 動かしている途中で発火すると、
 * 少し触れただけで画面が入れ替わる。
 */
fun Modifier.showQueueOnSwipeUp(onSwipeUp: () -> Unit): Modifier = composed {
    val threshold = with(LocalDensity.current) { SWIPE_UP_THRESHOLD.toPx() }
    val action by rememberUpdatedState(onSwipeUp)

    // 掴んでいる間だけ意味を持つ値なので Composable に閉じる（docs/06 §1.2）。
    var travelled by remember { mutableStateOf(0f) }

    draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { travelled += it },
        onDragStopped = {
            // 上へ動かすと負。
            if (travelled < -threshold) action()
            travelled = 0f
        },
    )
}

/**
 * 一覧を**先頭からさらに下へ引く**と [onCollapse] を呼ぶ（docs/adr/0067 決定2・決定3）。
 *
 * **一覧が先頭に居るときだけ横取りする。** 下スワイプは一覧を動かす操作でもあるので、
 * いつでも奪うと上の曲を見られなくなる（決定3）。
 *
 * 当初は「一覧が余らせた動き」を [NestedScrollConnection.onPostScroll] で拾う形にしたが、
 * **これでは何も来なかった**（2026-09-14 に実機で判明）。
 * Android の伸び縮みの演出（stretch overscroll）が**余りを先に消費する**ため。
 * 一覧より先（[NestedScrollConnection.onPreScroll]）で受け取る。
 */
fun Modifier.collapseOnPullDown(
    listState: LazyListState,
    onCollapse: () -> Unit,
): Modifier = composed {
    val threshold = with(LocalDensity.current) { PULL_DOWN_THRESHOLD.toPx() }
    val action by rememberUpdatedState(onCollapse)

    var pulled by remember { mutableStateOf(0f) }

    /**
     * この指の動きで**もう呼んだか**。
     *
     * **1回の操作で2度呼ぶと画面が2枚剥がれる。** 実機では一覧まで消えて
     * 真っ暗になった（2026-09-14）。指を離すまで二度と呼ばない。
     */
    var fired by remember { mutableStateOf(false) }

    val connection = remember(threshold, listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val atTop = listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0

                // 下へ動かすと正。**指で引いているときだけ**見る
                // （指を離した後の惰性で閉じると、意図しない場所で畳まれる）。
                if (!atTop || available.y <= 0f || source != NestedScrollSource.Drag) {
                    pulled = 0f
                    return Offset.Zero
                }

                // 呼んだ後も動きは消費し続ける。一覧が跳ねると畳んだ先で尾を引く。
                if (fired) return Offset(0f, available.y)

                pulled += available.y
                if (pulled > threshold) {
                    fired = true
                    pulled = 0f
                    action()
                }
                // 消費する。伸び縮みの演出に横取りさせない。
                return Offset(0f, available.y)
            }

            /** 指が離れた。次の操作のために戻す。 */
            override suspend fun onPreFling(available: Velocity): Velocity {
                fired = false
                pulled = 0f
                return Velocity.Zero
            }
        }
    }

    nestedScroll(connection)
}
