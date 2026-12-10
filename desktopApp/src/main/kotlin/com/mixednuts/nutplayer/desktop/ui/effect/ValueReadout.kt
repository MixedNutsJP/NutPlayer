package com.mixednuts.nutplayer.desktop.ui.effect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.SolidColor

/**
 * つまみの数値表示（docs/adr/0071 の続き、2026-12-11 の要望）。
 *
 * ```
 * ダブルクリック  → 入力欄になり、数値を直に打てる
 * Enter          → 確定
 * Esc / 外へ出る → 取り消し（打ちかけの値は捨てる）
 * 「0」ボタン     → その1本だけを既定へ戻す
 * ```
 *
 * ## なぜ直打ちが要るか
 *
 * **スライダーでは刻みを合わせられない。** 320dp の幅に 0〜100% を割り当てると
 * 1px が 0.3% になり、「ちょうど 50%」を指で出せない。
 * 聴き比べのために同じ値へ戻したい場面がある。
 *
 * ## なぜ「0」ボタンを別に置くか
 *
 * 直打ちでも 0 にはできるが、**戻すのは一番よく使う操作**で、
 * そのたびに「ダブルクリック → 0 → Enter」は多い。
 *
 * EQ は 0 dB、Filter は中央、VEFX は深さ 0 が「戻した状態」になる。
 * **どれも [resetTo] が決める**（0 とは限らない）。
 */
@Composable
fun ValueReadout(
    /** いまの値。表示用に整形済みの文字列は [format] が作る。 */
    value: Float,
    /** 表示の形。`"45%"` や `"+6.0dB"` など。**入力欄には出さない。** */
    format: (Float) -> String,
    /** 打ち込みを受けるときの範囲。外れた値は丸める。 */
    range: ClosedFloatingPointRange<Float>,
    /**
     * 打ち込まれた文字列を値にする。読めなければ null（打ち直しになる）。
     *
     * 単位が種類ごとに違う（% と dB）ので、**変換は呼び出し側が決める。**
     */
    parse: (String) -> Float?,
    /** 「0」ボタンで戻す先。EQ は 0 dB、Filter は中央。 */
    resetTo: Float,
    onChange: (Float) -> Unit,
    onSettled: () -> Unit,
    width: Dp = 72.dp,
) {
    // 開いている間だけ持てばよい値なので Composable に閉じる（docs/06 §1.2）。
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    /**
     * 一度でも焦点が当たったか。
     *
     * **これが無いと入力欄が開いた瞬間に閉じる。**
     * `BasicTextField` は最初の composition で `isFocused = false` を1回流すので、
     * 「焦点が外れたら取り消す」をそのまま書くと、
     * [FocusRequester.requestFocus] が走る前に自分で閉じてしまう。
     */
    var hasFocused by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }

    // 入力欄になった瞬間に焦点を当てる。**開くたびに1回**（`Unit` だと2度目が走らない）。
    androidx.compose.runtime.LaunchedEffect(editing) {
        if (editing) {
            hasFocused = false
            focusRequester.requestFocus()
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (editing) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        commit(draft, parse, range, onChange, onSettled)
                        editing = false
                    },
                ),
                modifier = Modifier
                    .width(width)
                    .focusRequester(focusRequester)
                    /*
                     * **焦点が外れたら取り消す。** 確定にすると、
                     * 打ちかけで別の場所を触っただけで値が変わる。
                     *
                     * **一度当たってから**でないと見ない（[hasFocused]）。
                     */
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            hasFocused = true
                        } else if (hasFocused) {
                            editing = false
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.Escape -> {
                                editing = false
                                true
                            }
                            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                commit(draft, parse, range, onChange, onSettled)
                                editing = false
                                true
                            }
                            else -> false
                        }
                    }
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(4.dp),
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )

        } else {
            Text(
                text = format(value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .width(width)
                    .clip(RoundedCornerShape(4.dp))
                    .pointerInput(value) {
                        detectTapGestures(
                            onDoubleTap = {
                                // **いまの値を入れておく。** 空欄から打ち直させない。
                                draft = plainOf(value)
                                editing = true
                            },
                        )
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

        ResetButton(
            enabled = value != resetTo,
            onClick = {
                onChange(resetTo)
                onSettled()
            },
        )
    }
}

/**
 * その1本だけを戻す。
 *
 * **既に戻っていれば押せない。** 押しても何も起きないものを押させない
 * （docs/adr/0052 決定6 と同じ考え方）。
 */
@Composable
private fun ResetButton(enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = "0",
        style = MaterialTheme.typography.labelSmall,
        color = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
        },
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(start = 4.dp)
            .width(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
    )
}

/** 打ち込まれた値を確定する。**読めなければ何もしない**（打ち直しになる）。 */
private fun commit(
    draft: String,
    parse: (String) -> Float?,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onSettled: () -> Unit,
) {
    val parsed = parse(draft.trim()) ?: return
    onChange(parsed.coerceIn(range.start, range.endInclusive))
    onSettled()
}

/**
 * 入力欄の初期値。**単位を付けない。**
 *
 * `45%` を出すと、打ち直すたびに `%` を消すことになる。
 */
private fun plainOf(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else "%.1f".format(value)
