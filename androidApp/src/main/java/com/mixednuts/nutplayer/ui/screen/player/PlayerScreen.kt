package com.mixednuts.nutplayer.ui.screen.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.ui.ScreenHeightClass
import com.mixednuts.nutplayer.ui.component.Artwork
import com.mixednuts.nutplayer.ui.component.EmptyMessage
import com.mixednuts.nutplayer.ui.component.HighResBadge
import com.mixednuts.nutplayer.ui.component.AddToPlaylistSheet
import com.mixednuts.nutplayer.ui.component.SettingsAction
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onCollapse: () -> Unit,
    onAudioEffectClick: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: PlaybackViewModel,
    /**
     * 開いた直後からキューを出すか（docs/adr/0067 決定4）。
     *
     * 上の階層からまとめて再生した人は**何が載ったかを知らない**ので出す。
     * 曲を1つ選んだ人は知っているので出さない。
     */
    initiallyShowingQueue: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val track = state.currentTrack
    var addingToPlaylist by remember { mutableStateOf(false) }

    // この画面の中で完結する値なので Composable に閉じる（docs/06 §1.2）。
    var showingQueue by remember { mutableStateOf(initiallyShowingQueue) }

    if (addingToPlaylist && track != null) {
        AddToPlaylistSheet(
            tracks = { listOf(track) },
            onDismiss = { addingToPlaylist = false },
        )
    }

    // 上部バーの高さも配置で変えるため、Scaffold の外で高さを測る。
    // **この Composable が実際に使える領域**を直接測れるのが利点で、
    // インセットや将来のマルチウィンドウを自分で計算しなくて済む。
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val layout = ScreenHeightClass.of(maxHeight.value.toInt())

        Scaffold(
            topBar = {
                when (layout) {
                    ScreenHeightClass.REGULAR -> RegularTopBar(
                        showAddToPlaylist = track != null,
                        onCollapse = onCollapse,
                        onAddToPlaylist = { addingToPlaylist = true },
                        onAudioEffectClick = onAudioEffectClick,
                        onSettingsClick = onSettingsClick,
                    )
                    ScreenHeightClass.COMPACT -> CompactTopBar(
                        showAddToPlaylist = track != null,
                        onCollapse = onCollapse,
                        onAddToPlaylist = { addingToPlaylist = true },
                        onAudioEffectClick = onAudioEffectClick,
                        onSettingsClick = onSettingsClick,
                    )
                }
            },
            // 既定の systemBars は displayCutout を含まない（docs/06 §5.5、adr/0020）。
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { inner ->
            if (track == null) {
                EmptyMessage("再生中の曲がありません。", Modifier.padding(inner))
                return@Scaffold
            }

            val body = Modifier.fillMaxSize().padding(inner)

            /*
             * キューはジャケットと曲情報の場所に出す（docs/adr/0067 決定1）。
             * **シークバーと再生ボタン列は残す**ので、眺めながら曲送りできる。
             */
            val queuePane: @Composable (Modifier) -> Unit = { paneModifier ->
                // 畳む判定が一覧の位置を見るので、状態はここで作って両方へ渡す（決定3）。
                val queueListState = rememberLazyListState()

                PlayerQueue(
                    queue = queue,
                    playingId = track.id,
                    coverUrlOf = viewModel::coverUrlOf,
                    onPlayIndex = viewModel::skipTo,
                    listState = queueListState,
                    // キューを下へ引くとミニプレイヤーまで畳む（決定2）。
                    modifier = paneModifier.collapseOnPullDown(queueListState, onCollapse),
                )
            }

            when (layout) {
                ScreenHeightClass.REGULAR -> RegularPlayer(
                    modifier = body,
                    state = state,
                    track = track,
                    mode = mode,
                    viewModel = viewModel,
                    showingQueue = showingQueue,
                    onShowQueue = { showingQueue = true },
                    queuePane = queuePane,
                )

                ScreenHeightClass.COMPACT -> CompactPlayer(
                    modifier = body,
                    state = state,
                    track = track,
                    mode = mode,
                    viewModel = viewModel,
                    showingQueue = showingQueue,
                    onShowQueue = { showingQueue = true },
                    queuePane = queuePane,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 上部バー

/** 通常の高さの画面。M3 の TopAppBar をそのまま使う（64dp）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegularTopBar(
    showAddToPlaylist: Boolean,
    onCollapse: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAudioEffectClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    TopAppBar(
        title = { },
        navigationIcon = {
            IconButton(onClick = onCollapse) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "閉じる")
            }
        },
        actions = {
            if (showAddToPlaylist) {
                IconButton(onClick = onAddToPlaylist) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = "プレイリストに追加",
                    )
                }
            }
            // 音を聴きながら調整したい場面が多いので、再生画面から直接開く。
            IconButton(onClick = onAudioEffectClick) {
                Icon(Icons.Filled.Tune, contentDescription = "オーディオ効果")
            }
            // 音質も聴きながら変えたくなる（docs/adr/0026）。
            SettingsAction(onSettingsClick)
        },
    )
}

/**
 * 低い画面用の上部バー。`TopAppBar` の 64dp に対し 48dp で、**16dp を稼ぐ**。
 *
 * **ボタンとアイコンは他の画面と同じ寸法にする。** `IconButton` の既定は
 * 48dp のタップ領域に 24dp のアイコンで、ライブラリの設定ボタンやアルバムの
 * メニューと同一。ここだけ大きさが違うと、画面を移った瞬間に違和感が出る。
 *
 * 薄くしているのは `TopAppBar` が持つ上下の余白ぶんだけで、
 * **押しやすさは削っていない**。
 */
@Composable
private fun CompactTopBar(
    showAddToPlaylist: Boolean,
    onCollapse: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onAudioEffectClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // topBar スロットにインセットは自動で入らない（TopAppBar が自前で持っているだけ）。
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
                ),
            )
            .height(COMPACT_BAR_HEIGHT)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCollapse) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "閉じる")
        }
        Spacer(Modifier.weight(1f))
        if (showAddToPlaylist) {
            IconButton(onClick = onAddToPlaylist) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = "プレイリストに追加",
                )
            }
        }
        IconButton(onClick = onAudioEffectClick) {
            Icon(Icons.Filled.Tune, contentDescription = "オーディオ効果")
        }
        // 低い画面でも 48dp × 4 = 192dp で、カバー画面の 352dp に収まる。
        SettingsAction(onSettingsClick)
    }
}

// ---------------------------------------------------------------- 本体

/** 縦積み。v2 からの配置をそのまま保つ。 */
@Composable
private fun RegularPlayer(
    modifier: Modifier,
    state: PlaybackState,
    track: Track,
    mode: PlaybackMode,
    viewModel: PlaybackViewModel,
    showingQueue: Boolean,
    onShowQueue: () -> Unit,
    queuePane: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showingQueue) {
            queuePane(Modifier.weight(1f))
            SeekBar(state, track, viewModel::seekTo, Modifier.fillMaxWidth())
            TransportBlock(state, mode, viewModel, playIconSize = 48.dp)
            return@Column
        }

        Artwork(
            url = viewModel.coverUrlOf(track),
            contentDescription = track.albumTitle,
            // **ジャケットを上へ払うとキューが出る**（docs/adr/0067 決定1）。
            modifier = Modifier.size(280.dp).showQueueOnSwipeUp(onShowQueue),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist.ifBlank { track.albumArtist.value },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            QualityRow(track)
        }

        SeekBar(state, track, viewModel::seekTo, Modifier.fillMaxWidth())
        TransportBlock(state, mode, viewModel, playIconSize = 48.dp)
    }
}

/**
 * 横並び。ジャケットを左、曲情報を右に置く（docs/adr/0020 決定4）。
 *
 * 高さ 339dp のカバー画面では、縦積みのままだとジャケットに 35dp しか残らず、
 * **操作行が画面外に出て再生を止められなくなる**。
 *
 * ジャケットは固定 dp にせず、**曲情報の行の高さに合わせて正方形にする**。
 * こうすると文字サイズや端末が変わっても破綻しない。
 */
@Composable
private fun CompactPlayer(
    modifier: Modifier,
    state: PlaybackState,
    track: Track,
    mode: PlaybackMode,
    viewModel: PlaybackViewModel,
    showingQueue: Boolean,
    onShowQueue: () -> Unit,
    queuePane: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showingQueue) {
            // 入れ替える場所が REGULAR と同じなので、低い画面でも同じ形で載る。
            queuePane(Modifier.weight(1f))
            SeekBar(state, track, viewModel::seekTo, Modifier.fillMaxWidth())
            TransportBlock(state, mode, viewModel, playIconSize = 44.dp)
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                url = viewModel.coverUrlOf(track),
                contentDescription = track.albumTitle,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .showQueueOnSwipeUp(onShowQueue),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist.ifBlank { track.albumArtist.value },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                QualityRow(track)
            }
        }

        SeekBar(state, track, viewModel::seekTo, Modifier.fillMaxWidth())
        TransportBlock(state, mode, viewModel, playIconSize = 44.dp)
    }
}

// ---------------------------------------------------------------- 共有部品

@Composable
private fun QualityRow(track: Track) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (track.quality.isHighResolution) HighResBadge()
        // 音源のスペックを示す。端末が実際にこの品質で出力しているかは別
        // （多くの端末は 48kHz にリサンプルする）。
        Text(
            text = qualityLabel(track.quality.sampleRateHz, track.quality.bitDepth),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SeekBar(
    state: PlaybackState,
    track: Track,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerPositionMs = when (state) {
        // Buffering を落とさない。未読込の位置へのシークは必ずここを通る（docs/adr/0024）。
        is PlaybackState.Buffering -> state.positionMs
        is PlaybackState.Playing -> state.positionMs
        is PlaybackState.Paused -> state.positionMs
        else -> 0L
    }
    val durationMs = (track.durationSeconds * MILLIS_PER_SECOND).toLong().coerceAtLeast(1L)

    // ドラッグ中と、シークがプレイヤーへ反映されるまでの間だけ画面が位置を持つ。
    // 曲が変われば remember ごと捨てる。
    var pendingMs by remember(track.id) { mutableStateOf<Long?>(null) }

    // **離した瞬間には手放さない。** seekTo は非同期で、反映までは古い位置が来る。
    // そこで手放すと、直そうとしている跳ね返りが小さく再現する。
    LaunchedEffect(playerPositionMs, pendingMs) {
        val target = pendingMs ?: return@LaunchedEffect
        if (abs(playerPositionMs - target) <= SEEK_SETTLED_TOLERANCE_MS) {
            pendingMs = null
        }
    }

    val shownMs = pendingMs ?: playerPositionMs

    Column(modifier = modifier) {
        Slider(
            value = (shownMs.toFloat() / durationMs).coerceIn(0f, 1f),
            // ドラッグ中はシークしない。指の動きの数だけ要求が飛ぶのを避ける。
            onValueChange = { pendingMs = (it * durationMs).toLong() },
            onValueChangeFinished = { pendingMs?.let(onSeek) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatMillis(shownMs), style = MaterialTheme.typography.labelSmall)
            Text(formatMillis(durationMs), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * 前へ / 再生 / 次へ / モード と、モード名のラベル。
 *
 * **ラベルは低い画面でも残す。** アイコンだけでは5状態を見分けられず
 * （`Shuffle` と `ShuffleOn` はほぼ同じ絵）、画面が小さいほどその困りごとは強くなる
 * （docs/adr/0019）。
 */
@Composable
private fun TransportBlock(
    state: PlaybackState,
    mode: PlaybackMode,
    viewModel: PlaybackViewModel,
    playIconSize: androidx.compose.ui.unit.Dp,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = viewModel::skipToPrevious) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "前の曲")
            }
            IconButton(onClick = viewModel::toggle) {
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
                    modifier = Modifier.size(playIconSize),
                )
            }
            IconButton(onClick = viewModel::skipToNext) {
                Icon(Icons.Filled.SkipNext, contentDescription = "次の曲")
            }
            PlaybackModeButton(mode = mode, onCycle = viewModel::cycleMode)
        }

        Text(
            text = mode.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 再生モードを巡回させる1ボタン（docs/adr/0019）。
 *
 * シャッフルとリピートでボタンを分けないのは、この画面に横幅の余裕が無いため。
 */
@Composable
private fun PlaybackModeButton(mode: PlaybackMode, onCycle: () -> Unit) {
    IconButton(onClick = onCycle) {
        Icon(
            imageVector = when (mode) {
                PlaybackMode.SEQUENTIAL, PlaybackMode.REPEAT_ALL -> Icons.Filled.Repeat
                PlaybackMode.REPEAT_ONE -> Icons.Filled.RepeatOne
                PlaybackMode.SHUFFLE -> Icons.Filled.Shuffle
                PlaybackMode.SHUFFLE_REPEAT_ALL,
                PlaybackMode.SHUFFLE_REPEAT_ONE,
                -> Icons.Filled.ShuffleOn
            },
            // 順再生だけ薄くする。「何も効いていない」ことを色で示す。
            tint = if (mode == PlaybackMode.SEQUENTIAL) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            contentDescription = "再生モード: ${mode.label}",
        )
    }
}

/**
 * 低い画面の上部バーの高さ。`IconButton` の既定タップ領域と同じ 48dp。
 *
 * これ未満にすると他の画面よりボタンが小さくなる。実機で 40dp まで詰めたところ、
 * **余白は 110dp ほど余ったまま押しにくくなっただけ**だった。
 * 縮めること自体が目的ではない。
 */
private val COMPACT_BAR_HEIGHT = 48.dp

private const val MILLIS_PER_SECOND = 1000

/**
 * シークがプレイヤーへ反映されたとみなす差。
 *
 * 厳密な一致は待てない。再生中は待っている間にも位置が進むため、
 * 0 を目指すと画面側の保持を永久に手放せなくなる（docs/adr/0024）。
 */
private const val SEEK_SETTLED_TOLERANCE_MS = 1_000L

private fun qualityLabel(sampleRateHz: Int, bitDepth: Int?): String {
    val khz = "%.1f".format(sampleRateHz / 1000.0).removeSuffix(".0")
    return if (bitDepth == null) "${khz}kHz" else "${khz}kHz / ${bitDepth}bit"
}

private fun formatMillis(millis: Long): String {
    val total = (millis / MILLIS_PER_SECOND).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}
