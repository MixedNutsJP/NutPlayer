package com.mixednuts.nutplayer.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable

/**
 * アプリバーに置く設定への導線（docs/adr/0026）。
 *
 * **同じ `IconButton` を画面ごとに書き写さない。** アイコンと読み上げ文言が
 * 画面ごとにずれると一貫性が崩れ、変えたいときに5箇所を直すことになる。
 *
 * 置き場所は `actions` の末尾。ただし ⋮ がある画面ではその左に入れる
 * （オーバーフローは常に最も右、という Material の慣習に合わせる）。
 */
@Composable
fun SettingsAction(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Settings, contentDescription = "設定")
    }
}
