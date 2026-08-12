package com.mixednuts.nutplayer.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.playback.PlaybackState

/**
 * 一覧と詳細の下端に常駐するプレーヤー。
 *
 * 何も再生していないときは表示しない。
 *
 * **右スワイプで片付けられる**（docs/adr/0023）。
 * 一時停止は [PlaybackState.Paused] が曲を保持するため、
 * これが無いと一度再生した後は消す手段が無かった。
 */
@Composable
fun MiniPlayer(
    state: PlaybackState,
    artworkUrl: String?,
    onToggle: () -> Unit,
    onSkipNext: () -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return

    // 何も再生していない状態へ落ちれば、この Composable ごと消える。
    // 消えるときに remember も破棄されるので、次の再生では初期状態から始まる。
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            val dismissed = value == SwipeToDismissBoxValue.StartToEnd
            if (dismissed) onDismiss()
            dismissed
        },
        positionalThreshold = { totalDistance -> totalDistance * DISMISS_THRESHOLD_FRACTION },
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier
            .fillMaxWidth()
            // MainActivity が enableEdgeToEdge しているため、描画領域は自分で避ける。
            // **Scaffold は bottomBar にインセットを適用しない**（bottomBar 側の責務）。
            // systemBars では displayCutout を含まないので safeDrawing を使う。
            // Flip6 のカバー画面は右下に切り欠きがあり、既定のままだと
            // 一時停止・次の曲がその下に潜り込んで押せない（docs/adr/0020）。
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
            )
            // 左端から始まる右スワイプは OS の「戻る」に奪われる。
            // 影響するのは端から 20dp 前後だけだが、そこも塞いでおく。
            // API 29 未満では何もしない（docs/adr/0023）。
            .systemGestureExclusion(),
        // 左方向は使わない。要望が右スワイプだったため（docs/adr/0023 決定2）。
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = { DismissBackground() },
    ) {
        Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
            Row(
                modifier = Modifier
                    .clickable(onClick = onExpand)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Artwork(
                    url = artworkUrl,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                )
                TwoLineText(
                    primary = track.title,
                    secondary = track.artist.ifBlank { track.albumArtist.value },
                    modifier = Modifier.weight(1f),
                )
                if (state is PlaybackState.Buffering) {
                    LinearProgressIndicator(
                        modifier = Modifier.size(width = 24.dp, height = 2.dp),
                    )
                } else {
                    IconButton(onClick = onToggle) {
                        Icon(
                            imageVector = if (state is PlaybackState.Playing) {
                                Icons.Filled.Pause
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = if (state is PlaybackState.Playing) {
                                "一時停止"
                            } else {
                                "再生"
                            },
                        )
                    }
                }
                IconButton(onClick = onSkipNext) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "次の曲")
                }
            }
        }
    }
}

/**
 * スワイプ中に下から現れる面。
 *
 * **スワイプはそれ自体では見えない操作**なので、指を動かした瞬間に
 * 停止アイコンが出るようにして気づけるようにする（docs/adr/0023 決定3）。
 */
@Composable
private fun DismissBackground() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            imageVector = Icons.Filled.Stop,
            contentDescription = "再生を停止して閉じる",
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

/**
 * 既定の 50% はカバー画面（幅 352dp）で 176dp のドラッグを要し、長すぎる。
 * 下げすぎると一覧をスクロールする指の横ぶれで誤爆するため 40% から始める。
 */
private const val DISMISS_THRESHOLD_FRACTION = 0.4f
