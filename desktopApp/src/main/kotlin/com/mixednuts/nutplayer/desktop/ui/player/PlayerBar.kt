package com.mixednuts.nutplayer.desktop.ui.player

import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import com.mixednuts.nutplayer.desktop.ui.component.HighResBadge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.audio.AudioDevice
import com.mixednuts.nutplayer.desktop.audio.BitPerfectObstacle
import com.mixednuts.nutplayer.desktop.audio.BitPerfectVerdict
import com.mixednuts.nutplayer.desktop.audio.OutputControl
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.audio.OutputStatus
import com.mixednuts.nutplayer.desktop.audio.OutputTransport
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.model.Track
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
    outputControl: OutputControl,
    onVolumeSettled: () -> Unit,
    onSelectOutput: (OutputSettings) -> Unit,
    isQueueOpen: Boolean,
    onToggleQueue: () -> Unit,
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
            /*
             * **曲送りはキューが載っていれば押せる**（docs/adr/0064 決定1）。
             *
             * エンジンは末尾でも先頭でも回り込む（`moveTo(wrap = true)`）ので、
             * 押せば必ず効く。以前は「並びの末尾か」で出し分けており、
             * **押せば効くのに押せないように見せていた。**
             */
            val hasQueue = queue.tracks.isNotEmpty()

            TransportButton("⏮", enabled = hasQueue, onClick = controller::skipToPrevious)
            TransportButton(
                label = if (state.isActive) "⏸" else "▶",
                enabled = track != null,
                onClick = { if (state.isActive) controller.pause() else controller.play() },
            )
            TransportButton("⏭", enabled = hasQueue, onClick = controller::skipToNext)

            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = track?.title ?: "再生していません",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    /*
                     * **音源がハイレゾであること**を示す。すぐ下に出る
                     * `48kHz → 192kHz` と BP バッジは**出力の実際**で、別のことを言っている
                     * （docs/adr/0049）。HR が点いていて BP が消えている状態は矛盾ではない。
                     */
                    if (track?.quality?.isHighResolution == true) HighResBadge()
                }
                Text(
                    text = describe(state, track?.artist),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            VolumeSlider(control = volumeControl, onSettled = onVolumeSettled)

            // 再生モードは1ボタンの巡回。Android 版と同じ考え方（docs/adr/0019）。
            PlaybackModeButton(mode = mode, onCycle = { controller.setMode(mode.next()) })

            /*
             * キューの面の開閉（docs/adr/0062 決定2）。
             *
             * **何曲載っているかをここに出す。** 閉じている間、キューの大きさを
             * 知る手立てが他に無い。「ケラケラ」で押したものが 80 曲なのか
             * 3 曲なのかは、押した本人にも分からない。
             */
            QueueButton(
                isOpen = isQueueOpen,
                trackCount = queue.tracks.size,
                onClick = onToggleQueue,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            SeekBar(
                state = state,
                durationSeconds = track?.durationSeconds ?: 0.0,
                controller = controller,
                modifier = Modifier.weight(1f),
            )
            // **出力まわりは右端にまとめる**（docs/adr/0049 決定5）。
            OutputCluster(control = outputControl, onSelect = onSelectOutput, track = track)
        }
    }
}

/**
 * 出力まわり（docs/adr/0049）。**機器・方式・実際の形式を右端にまとめる。**
 *
 * TuneBrowser が右下に出しているのと同じ並び。散らすと、
 * 「いま何で出ているか」を知るのに目が何度も往復する。
 */
@Composable
private fun OutputCluster(
    control: OutputControl,
    onSelect: (OutputSettings) -> Unit,
    track: Track?,
) {
    val settings by control.outputSettings.collectAsState()
    val status by control.outputStatus.collectAsState()
    val devices by control.devices.collectAsState()
    val error by control.outputError.collectAsState()

    // 開いている間だけ持てばよい値なので Composable に閉じる（docs/06 §1.2）。
    var showingDevices by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 260.dp).padding(end = 8.dp),
            )
        }

        /*
         * **「成立している」と言うのは本当にそうなっているときだけ**（docs/adr/0049）。
         * 開けたことは根拠にならない。成立しない理由は [FormatReadout] へ出す。
         *
         * [verdict] が null なら**判定の材料が無い**（鳴らしていない、
         * あるいは曲の形式が分からない）。不成立と混同しない。
         */
        val transport = OutputTransport.of(settings.mode)
        val requested = settings.mode.isBitPerfect
        val verdict = track?.quality?.let { status?.verdictFor(it.sampleRateHz, it.bitDepth) }

        FormatReadout(
            status = status,
            track = track,
            // 頼んでいないことの「できていない理由」は出さない。うるさいだけ。
            obstacles = if (requested) (verdict as? BitPerfectVerdict.Blocked)?.obstacles else null,
        )

        /*
         * **経路は二択なので、両方を並べて選ばれている方を点ける**（docs/adr/0052）。
         *
         * 当初は「いまの経路」を1つ出して押すと切り替わる形にしていたが、
         * **二択なのに片方が必ず消灯している**状態になり、
         * 「共有を選ぶボタン」に見えて押すと排他になった。選択肢は選択肢として並べる。
         */
        OutputTransport.entries.forEach { option ->
            Badge(
                label = option.label,
                tone = if (option == transport) BadgeTone.ON else BadgeTone.OFF,
                onClick = {
                    // BP の入切は持ち越す。**経路を選び直しただけで音が変わらない。**
                    onSelect(settings.copy(mode = option.modeFor(settings.mode.isBitPerfect)))
                },
            )
        }

        /*
         * 共有のまま BP を点けられる。点けても機器は占有せず、共有モードで動く。
         * **排他は常に BP** なので、そちらでは押せないように見せる。
         *
         * **点いているかは「頼んだか」で決まる**（docs/adr/0052 決定4 の追記）。
         * 成立したかどうかは色と `?` で分ける。成立で点灯を兼ねると、
         * 何も鳴らしていない間ずっと消灯し、切っているように見える。
         */
        val bitPerfect = BitPerfectState.of(requested, verdict)
        Badge(
            label = bitPerfect.label,
            tone = bitPerfect.tone,
            enabled = transport.canToggleBitPerfect,
            onClick = {
                onSelect(settings.copy(mode = OutputTransport.toggleBitPerfect(settings.mode)))
            },
        )

        Box {
            Badge(
                label = status?.deviceName ?: currentDeviceLabel(settings, devices),
                // 機器の名前は状態ではなく**押し先**。点灯の意味を持たせない。
                tone = BadgeTone.OFF,
                maxWidth = 220.dp,
                onClick = {
                    // 抜き差しで変わる。**開くたびに数え直す。**
                    control.refreshDevices()
                    showingDevices = true
                },
            )
            DropdownMenu(expanded = showingDevices, onDismissRequest = { showingDevices = false }) {
                devices.forEach { device ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (device.isDefault && device.id.isNotEmpty()) {
                                    "${device.name}（既定）"
                                } else {
                                    device.name
                                },
                            )
                        },
                        onClick = {
                            onSelect(settings.copy(deviceId = device.id))
                            showingDevices = false
                        },
                    )
                }
            }
        }
    }
}

/**
 * 音源と機器の形式（docs/adr/0049 決定4）。
 *
 * **要求と結果を並べる。** 共有モードでは Windows のミキサーが形式を決めるので、
 * 音源のレートがそのまま出ているとは限らない。一致していれば `=`、違えば `→`。
 */
@Composable
private fun FormatReadout(
    status: OutputStatus?,
    track: Track?,
    obstacles: List<BitPerfectObstacle>?,
) {
    if (status == null) {
        Text(
            text = "—",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        return
    }

    val source = track?.quality
    val sourceText = source?.let {
        "${formatKhz(it.sampleRateHz)}/${it.bitDepth?.let { bits -> "${bits}bit" } ?: "-"}"
    }
    val deviceText = "${formatKhz(status.nativeSampleRateHz)}/${status.nativeBitDepth}bit"

    val format = listOfNotNull(sourceText, deviceText)
        .joinToString(if (status.isPassthrough) " = " else " → ")

    /*
     * **成立しない理由をここへ添える**（docs/adr/0052）。
     *
     * 「Bit P?」だけでは何を直せばよいか分からない。共有 BP はレート・APO・
     * エンジンの変換・機器の音量と関門が多く、どれで落ちたかで対処が変わる。
     *
     * ただし**矢印がすでに言っていることは繰り返さない。**
     * `48kHz → 192kHz` と出ているところへ「レートが違う・変換している」を
     * 足しても情報は増えず、行が伸びて後ろの理由が切れる（実際に切れた）。
     */
    val spoken = if (status.isPassthrough) {
        emptySet()
    } else {
        setOf(BitPerfectObstacle.RATE_MISMATCH, BitPerfectObstacle.ENGINE_CONVERTING)
    }
    val extra = obstacles?.filterNot { it in spoken }.orEmpty()

    Text(
        text = if (extra.isEmpty()) {
            format
        } else {
            "$format（${extra.joinToString("・") { it.label }}）"
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (status.isPassthrough && obstacles.isNullOrEmpty()) {
            MaterialTheme.colorScheme.onSurface
        } else {
            // 変換が挟まっている。**ビットパーフェクトではない**ことを黙らせない。
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 440.dp).padding(horizontal = 8.dp),
    )
}

/**
 * 再生バーの小さなつまみ。
 *
 * [enabled] が false のときは**押せず、押せないように見せる。**
 * 押しても何も起きないだけだと、壊れているのか仕様なのかが分からない。
 */
@Composable
private fun Badge(
    label: String,
    tone: BadgeTone,
    onClick: () -> Unit,
    maxWidth: Dp = Dp.Unspecified,
    enabled: Boolean = true,
) {
    val background = when (tone) {
        BadgeTone.ON -> MaterialTheme.colorScheme.primary
        // **点いているが言い切れない。** 消灯と混同されない程度に控えめな色。
        BadgeTone.UNCERTAIN -> MaterialTheme.colorScheme.secondaryContainer
        BadgeTone.OFF -> MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = when (tone) {
        BadgeTone.ON -> MaterialTheme.colorScheme.onPrimary
        BadgeTone.UNCERTAIN -> MaterialTheme.colorScheme.onSecondaryContainer
        BadgeTone.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        // 押せないものは押せないように見せる（docs/adr/0052 決定6）。
        color = if (enabled) foreground else foreground.copy(alpha = 0.5f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(start = 6.dp)
            .let { if (maxWidth == Dp.Unspecified) it else it.widthIn(max = maxWidth) }
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** まだ何も開いていないときに出す名前。 */
private fun currentDeviceLabel(settings: OutputSettings, devices: List<AudioDevice>): String =
    devices.firstOrNull { it.id == settings.deviceId }?.name
        ?: if (settings.deviceId.isEmpty()) AudioDevice.FollowSystem.name else "選択中の機器"

private fun formatKhz(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000}kHz" else "%.1fkHz".format(hz / 1000.0)

@Composable
private fun SeekBar(
    state: PlaybackState,
    durationSeconds: Double,
    controller: PlaybackController,
    modifier: Modifier = Modifier,
) {
    val durationMs = (durationSeconds * 1000).toLong().coerceAtLeast(1L)
    val positionMs = state.positionMsOrZero()

    /*
     * つまみを掴んでいる間は再生位置で上書きしない。
     * 上書きすると指の下でつまみが跳ね、狙った位置に置けない。
     * **確定するまで外に意味を持たない値**なので Composable に閉じる（docs/06 §1.2）。
     */
    var dragging by remember { mutableStateOf<Float?>(null) }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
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

/**
 * キューの面を開く／畳む（docs/adr/0062 決定2）。
 *
 * 開いている間は点灯させる。**畳んだ状態が既定**なので、
 * 点いていないことが異常に見えてはいけない。
 */
@Composable
private fun QueueButton(isOpen: Boolean, trackCount: Int, onClick: () -> Unit) {
    Text(
        text = if (trackCount == 0) "キュー" else "キュー $trackCount",
        style = MaterialTheme.typography.bodySmall,
        color = if (isOpen) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(
                if (isOpen) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun PlaybackModeButton(mode: PlaybackMode, onCycle: () -> Unit) {
    Icon(
        imageVector = PlaybackModeIcon.of(mode),
        // 順再生だけ薄くする。**「何も効いていない」ことを色で示す**（Android 版と同じ）。
        tint = if (mode == PlaybackMode.SEQUENTIAL) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.primary
        },
        contentDescription = "再生モード: ${mode.label}",
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onCycle)
            .padding(6.dp)
            .size(20.dp),
    )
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
    PlaybackState.Idle -> ""
    is PlaybackState.Buffering -> "読み込み中…"
    is PlaybackState.Failed -> "再生できません: ${AppErrorText.of(state.error)}"
    else -> artist.orEmpty()
}

private fun formatTime(millis: Long): String {
    val totalSeconds = millis / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
