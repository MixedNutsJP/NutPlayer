package com.mixednuts.nutplayer.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackState

/**
 * 画面下の再生バー。
 *
 * 触るのは [PlaybackController] だけで、実装（miniaudio か Media3 か）を知らない。
 * Android 版のミニプレイヤーとは別に作る。**デスクトップは画面が広く、
 * 折りたたんで隠す理由が無い**（docs/adr/0023 でスワイプ退避を入れたのは携帯の事情）。
 */
@Composable
fun PlayerBar(
    controller: PlaybackController,
    volumeControl: VolumeControl,
    onVolumeSettled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val queue by controller.queue.collectAsState()
    val mode by controller.mode.collectAsState()

    val track = state.currentTrack

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TransportButton("⏮", enabled = queue.hasPrevious, onClick = controller::skipToPrevious)
            TransportButton(
                label = if (state.isActive) "⏸" else "▶",
                enabled = track != null,
                onClick = { if (state.isActive) controller.pause() else controller.play() },
            )
            TransportButton("⏭", enabled = queue.hasNext, onClick = controller::skipToNext)

            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    text = track?.title ?: "再生していません",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = describe(state, track?.artist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            VolumeSlider(control = volumeControl, onSettled = onVolumeSettled)

            // 再生モードは1ボタンの巡回。Android 版と同じ考え方（docs/adr/0019）。
            TransportButton(mode.label, enabled = true, onClick = { controller.setMode(mode.next()) })
        }

        SeekBar(state = state, durationSeconds = track?.durationSeconds ?: 0.0, controller = controller)
    }
}

@Composable
private fun SeekBar(
    state: PlaybackState,
    durationSeconds: Double,
    controller: PlaybackController,
) {
    val durationMs = (durationSeconds * 1000).toLong().coerceAtLeast(1L)
    val positionMs = state.positionMsOrZero()

    /*
     * つまみを掴んでいる間は再生位置で上書きしない。
     * 上書きすると指の下でつまみが跳ね、狙った位置に置けない。
     * **確定するまで外に意味を持たない値**なので Composable に閉じる（docs/06 §1.2）。
     */
    var dragging by remember { mutableStateOf<Float?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatTime(dragging?.let { (it * durationMs).toLong() } ?: positionMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp),
        )
        Slider(
            value = dragging ?: (positionMs.toFloat() / durationMs).coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { controller.seekTo((it * durationMs).toLong()) }
                dragging = null
            },
            enabled = state.currentTrack != null,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatTime(durationMs),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp).width(48.dp),
        )
    }
}

/**
 * 音量（docs/adr/0048）。
 *
 * **ビットパーフェクトのときは無効にして出したままにする。** 消すと
 * 「なぜ無いのか」が分からない。押せない理由は文字で添える。
 *
 * 覚えるのは**つまみを離したとき**だけ。動かしている最中に保存すると、
 * 1回の操作でファイルを何十回も書くことになる。
 */
@Composable
private fun VolumeSlider(control: VolumeControl, onSettled: () -> Unit) {
    val volume by control.volume.collectAsState()
    val adjustable by control.isAdjustable.collectAsState()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 12.dp),
    ) {
        TransportButton(
            label = if (volume.isMuted) "🔇" else "🔊",
            enabled = adjustable,
            // 押すたびに無音と全開を往復する。細かく戻すのはつまみの仕事。
            onClick = {
                control.setVolume(if (volume.isMuted) PlaybackVolume.Full else PlaybackVolume.Muted)
                onSettled()
            },
        )
        Slider(
            value = volume.value,
            onValueChange = { control.setVolume(PlaybackVolume.of(it)) },
            onValueChangeFinished = onSettled,
            enabled = adjustable,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = if (adjustable) "${volume.percent}%" else "BP",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp).width(40.dp),
        )
    }
}

@Composable
private fun TransportButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        },
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun PlaybackState.positionMsOrZero(): Long = when (this) {
    is PlaybackState.Buffering -> positionMs
    is PlaybackState.Playing -> positionMs
    is PlaybackState.Paused -> positionMs
    PlaybackState.Idle, is PlaybackState.Failed -> 0L
}

private fun describe(state: PlaybackState, artist: String?): String = when (state) {
    PlaybackState.Idle -> "一覧から曲を選ぶと再生します"
    is PlaybackState.Buffering -> "読み込み中…"
    is PlaybackState.Failed -> "再生できません: ${state.error}"
    else -> artist.orEmpty()
}

private fun formatTime(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
