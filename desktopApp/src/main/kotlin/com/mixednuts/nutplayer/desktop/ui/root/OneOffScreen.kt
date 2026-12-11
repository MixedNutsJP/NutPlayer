package com.mixednuts.nutplayer.desktop.ui.root

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.audio.OutputControl
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
import com.mixednuts.nutplayer.desktop.openfile.OpenFilePlayer
import com.mixednuts.nutplayer.desktop.ui.player.PlayerBar
import com.mixednuts.nutplayer.domain.playback.PlaybackController

/**
 * 外から開かれた1曲だけを鳴らす画面（docs/adr/0080 決定2）。
 *
 * **出所を選ぶ前でも出る。** ライブラリにもセッションにも依らない
 * （docs/adr/0079 決定11。「音楽を開いたのに設定を聞かれる」を起こさない）。
 *
 * ## 何を出さないか
 *
 * 一覧・設定・プレイリストを**出さない。**
 * 出所を選んでいないので、押せても意味のあることが起きない
 * （ADR-0080 却下案「`Ready` に入れてしまう」の理由）。
 *
 * ## [PlayerBar] を複製しない（決定2）
 *
 * 再生操作の直しが2箇所になる。[PlayerBar] は
 * `controller` / `volumeControl` / `outputControl` しか要らず、
 * **どれもログインと無関係に組み立てられている**ので、そのまま使える。
 */
@Composable
fun OneOffScreen(
    openFiles: OpenFilePlayer,
    controller: PlaybackController,
    volumeControl: VolumeControl,
    outputControl: OutputControl,
    onVolumeSettled: () -> Unit,
    onSelectOutput: (OutputSettings) -> Unit,
    /** ライブラリへ進む（決定7）。**袋小路にしない。** */
    onLeave: () -> Unit,
) {
    val current by openFiles.current.collectAsState()
    val notice by openFiles.notice.collectAsState()

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    /*
                     * **鳴らせなかった理由をここで出す**（決定5・docs/adr/0079 決定9）。
                     *
                     * 一覧の中でしか描いていなかったので、選択画面やログイン画面から
                     * 開くと**無言で何も起きなかった**（ADR-0080 背景）。
                     */
                    notice?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }

                    current?.let { oneOff ->
                        Text(
                            text = oneOff.track.title,
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = oneOff.track.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        /*
                         * **ライブラリの曲ではないことを言う。**
                         * 一覧を探しても無いので、言わないと「取り込みに失敗した」に見える
                         * （docs/adr/0079 決定3）。
                         */
                        Text(
                            text = "この曲はライブラリに入りません。閉じると消えます。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }

                    TextButton(onClick = onLeave) {
                        Text("ライブラリを使う")
                    }
                }
            }

            PlayerBar(
                controller = controller,
                volumeControl = volumeControl,
                outputControl = outputControl,
                onVolumeSettled = onVolumeSettled,
                onSelectOutput = onSelectOutput,
                // キューの面は出さない。**単発は1曲しか無い**（docs/adr/0079 決定1）。
                isQueueOpen = false,
                onToggleQueue = {},
            )
        }
    }
}
