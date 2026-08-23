package com.mixednuts.nutplayer.desktop.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalFocusManager

/**
 * **押した当人が消える**操作を包む（→ [ADR-0057](../../../../../../../../docs/adr/0057-keep-the-focus-node-chain-stable-while-browsing-folders.md)）。
 *
 * ## なぜ要るか
 *
 * Compose Desktop は `clickable` を**マウスで押しただけで焦点を移す**
 * （`Clickable.kt` の `requestFocusWhenInMouseInputMode`。desktop では常に有効で、
 * 切る口が無い）。つまり押した瞬間、焦点はその部品に載っている。
 *
 * その部品が押した結果として composition から外れると、焦点を持ったまま消える。
 * Compose 1.7.3 の `clearChildFocus()` は**子が既に外れていると
 * 「片付いた」と答えて親の状態を戻さない**（`FocusTransactions.kt:190`）ため、
 * 祖先が `ActiveParent` のまま取り残される。
 *
 * ```
 * 押す → 焦点が載る → 消える → 祖先が ActiveParent（子は居ない）
 *                                    ↓
 *   次にどこかを押した時点で IllegalArgumentException: ActiveParent with no focused child
 * ```
 *
 * **落ちるのは押した場所と関係が無い。** 種を蒔いた操作と落ちる操作が離れるので、
 * 落ちた場所を見ても原因に辿り着けない。
 *
 * ## 使うところ
 *
 * 押した結果その部品が消えるもの。献立の項目、行を消す「×」、
 * 押すと表示が入れ替わるボタン。**ただの遷移や再生には要らない。**
 */
@Composable
fun rememberSelfRemovingClick(onClick: () -> Unit): () -> Unit {
    val focusManager = LocalFocusManager.current
    return {
        // 先に外す。消えてから外そうとしても、外す相手がもう居ない。
        focusManager.clearFocus(force = true)
        onClick()
    }
}
