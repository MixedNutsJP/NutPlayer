package com.mixednuts.nutplayer.desktop.ui.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.ui.component.rememberSelfRemovingClick
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary

/**
 * 曲やアルバムをプレイリストへ入れる導線（docs/adr/0055 の追記）。
 *
 * **一覧側にプレイリストの知識を持ち込まない。** 押されたら
 * 「どれへ入れるか」だけを返し、何を入れるかは呼び出し側が決める。
 * アルバムの1曲でも、フォルダ配下の全曲でも同じものが使える。
 *
 * 一覧が空でも**「新規」だけは出す。** 1つも無いときに押せないと、
 * 最初の1つを作る場所が別に要る。
 */
@Composable
fun AddToPlaylistButton(
    playlists: List<PlaylistSummary>,
    /** 「新規」を選んだときに付ける名前。アルバム名やフォルダ名を渡す。 */
    newPlaylistName: String,
    onAddTo: (PlaylistId) -> Unit,
    onAddToNew: (String) -> Unit,
    label: String = "＋",
) {
    // 開いている間だけの状態なので Composable に閉じる（docs/06 §1.2）。
    var expanded by remember { mutableStateOf(false) }

    /*
     * **閉じる前に焦点を外す**（docs/adr/0057）。
     *
     * 献立の項目は `clickable` なので、押した瞬間に焦点がそこへ載る。
     * その項目を持ったまま `expanded = false` にすると**焦点ごと消える。**
     * 理由と何が起きるかは [rememberSelfRemovingClick] に書いてある。
     */
    val dismiss = rememberSelfRemovingClick { expanded = false }

    Box {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable { expanded = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )

        DropdownMenu(expanded = expanded, onDismissRequest = dismiss) {
            DropdownMenuItem(
                text = { Text("新規「$newPlaylistName」") },
                onClick = {
                    onAddToNew(newPlaylistName)
                    dismiss()
                },
            )
            if (playlists.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
            playlists.forEach { playlist ->
                DropdownMenuItem(
                    text = { Text("${playlist.name}（${playlist.trackCount} 曲）") },
                    onClick = {
                        onAddTo(playlist.id)
                        dismiss()
                    },
                )
            }
        }
    }
}
