package com.mixednuts.nutplayer.desktop.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.domain.folder.FolderNode
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.desktop.audio.OutputControl
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
import com.mixednuts.nutplayer.desktop.data.QueuePaneSettings
import com.mixednuts.nutplayer.desktop.image.CoverLoader
import com.mixednuts.nutplayer.desktop.ui.component.HighResBadge
import com.mixednuts.nutplayer.desktop.ui.component.TrackText
import com.mixednuts.nutplayer.desktop.ui.queue.QueuePane
import com.mixednuts.nutplayer.desktop.ui.effect.EffectPane
import com.mixednuts.nutplayer.desktop.ui.effect.EffectPresenter
import com.mixednuts.nutplayer.desktop.ui.player.PlayerBar
import com.mixednuts.nutplayer.desktop.ui.playlist.AddToPlaylistButton
import kotlinx.coroutines.launch
import com.mixednuts.nutplayer.desktop.ui.playlist.PlaylistPanes
import com.mixednuts.nutplayer.desktop.ui.playlist.PlaylistPresenter
import com.mixednuts.nutplayer.desktop.ui.settings.SettingsPane
import com.mixednuts.nutplayer.desktop.update.UpdatePresenter
import com.mixednuts.nutplayer.desktop.ui.settings.SettingsPresenter
import java.awt.Cursor

/**
 * ライブラリ画面。
 *
 * **Android 版の画面は移植しない**（docs/adr/0033 決定1）。
 * 縦長の携帯向けレイアウトを横長のウィンドウへ出すと引き伸ばしたスマホアプリになる。
 * デスクトップは常時表示のサイドバーと、**アルバムと曲を並べて見せる2ペイン**にする。
 */
@Composable
fun LibraryScreen(
    presenter: LibraryPresenter,
    settingsPresenter: SettingsPresenter,
    updatePresenter: UpdatePresenter,
    playlistPresenter: PlaylistPresenter,
    effectPresenter: EffectPresenter,
    controller: PlaybackController,
    volumeControl: VolumeControl,
    outputControl: OutputControl,
    onVolumeSettled: () -> Unit,
    onEffectsSettled: () -> Unit,
    onSelectOutput: (OutputSettings) -> Unit,
    covers: CoverLoader,
    savedQueuePane: QueuePaneSettings,
    onQueuePaneSettled: (QueuePaneSettings) -> Unit,
    syncNotice: String? = null,
    /** 音源が読めなかったときの知らせ（docs/adr/0073 決定3）。 */
    playbackNotice: kotlinx.coroutines.flow.StateFlow<String?>? = null,
    /** 外から開かれた音源を鳴らせなかったときの知らせ（docs/adr/0079 決定9）。 */
    openFileNotice: kotlinx.coroutines.flow.StateFlow<String?>? = null,
    onDismissOpenFileNotice: () -> Unit = {},
) {
    val state by presenter.uiState.collectAsState()

    // 選んでいる軸は、この画面の中で完結する値なので Composable に閉じる（docs/06 §1.2）。
    var axis by remember { mutableStateOf(LibraryAxis.ARTISTS) }

    // 効果／設定のどちらを出しているか。null なら一覧（docs/adr/0046・0051）。
    var tool by remember { mutableStateOf<ToolPane?>(null) }

    /*
     * キューの面（docs/adr/0062 決定2）。**覚えた値から始める。**
     *
     * 書き戻すのは開閉を切り替えたときと、仕切りから指を離したときだけ。
     * 掴んでいる間ずっと書くと、1回の操作でファイルを何十回も書くことになる
     * （音量と同じ考え方。→ ADR-0048）。
     */
    var queuePane by remember { mutableStateOf(savedQueuePane) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 同期が失敗していても一覧は出す。**理由を黙って隠さない**（docs/adr/0042）。
            syncNotice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            /*
             * 音源が読めなかったときの知らせ（docs/adr/0073 決定3）。
             *
             * **曲が黙って飛ぶのをやめる。** 落とし直して鳴ったなら
             * それ以上は言わないので、出たままにはならない。
             */
            val readNotice by (playbackNotice ?: kotlinx.coroutines.flow.MutableStateFlow(null))
                .collectAsState()
            readNotice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            /*
             * 外から開かれた音源を鳴らせなかったときの知らせ（docs/adr/0079 決定9）。
             *
             * **押せば消える。** 鳴らせない形式・見つからない・読み取れないの3つ。
             */
            val openNotice by (openFileNotice ?: kotlinx.coroutines.flow.MutableStateFlow(null))
                .collectAsState()
            openNotice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onDismissOpenFileNotice)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            /*
             * 鳴らせない曲を押したときの知らせ（docs/adr/0070 決定10）。
             *
             * **押せば消える。** 出しっぱなしにすると、次に何を押しても
             * 同じ文言が出ているように見える。
             */
            val notice by presenter.notice.collectAsState()
            notice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = presenter::dismissNotice)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            Row(modifier = Modifier.weight(1f)) {
                Sidebar(
                    selected = axis,
                    onSelect = {
                        axis = it
                        tool = null
                        presenter.resetSelection()
                    },
                    selectedTool = tool,
                    onSelectTool = { tool = it },
                    modifier = Modifier.width(200.dp).fillMaxHeight(),
                )
                VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

                if (tool != null) {
                    when (tool) {
                        ToolPane.SETTINGS -> SettingsPane(
                            presenter = settingsPresenter,
                            updatePresenter = updatePresenter,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )

                        else -> EffectPane(
                            presenter = effectPresenter,
                            onSettled = onEffectsSettled,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                } else {
                    when (val current = state) {
                        LibraryUiState.Loading -> Box(modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        is LibraryUiState.Ready -> BrowsePanes(
                            axis = axis,
                            state = current,
                            presenter = presenter,
                            playlistPresenter = playlistPresenter,
                            playingId = controller.state.collectAsState().value.currentTrack?.id,
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            PlayerBar(
                controller = controller,
                volumeControl = volumeControl,
                outputControl = outputControl,
                onVolumeSettled = onVolumeSettled,
                onSelectOutput = onSelectOutput,
                isQueueOpen = queuePane.isOpen,
                /*
                 * **窓の大きさは変えない**（docs/adr/0065 決定1）。面は窓の中で場所を分ける。
                 *
                 * 以前は開くと窓ごと下へ伸ばしていたが、Compose は**古い窓の大きさで
                 * レイアウトする**ため、1フレームだけ一覧が潰れて画面がちらついた。
                 * 一覧が狭ければ窓を広げてもらう。**大きさは覚えるので調整は1回で済む**（決定2）。
                 */
                onToggleQueue = {
                    queuePane = queuePane.copy(isOpen = !queuePane.isOpen)
                    onQueuePaneSettled(queuePane)
                },
            )

            /*
             * キューは**再生バーより下**へ伸ばす（docs/adr/0062 決定1 の追記）。
             *
             * 上に出すと、**開くたびに再生バーが下から浮き上がって見える。**
             * 出したり畳んだりするものが、常に同じ場所にある再生バーを押し上げるのは落ち着かない。
             * 伸びるのは窓の下端側だけにする。
             */
            if (queuePane.isOpen) {
                QueueSplitter(
                    onDrag = { deltaDp ->
                        queuePane = queuePane.copy(
                            heightDp = (queuePane.heightDp - deltaDp).coerceIn(
                                QueuePaneSettings.MINIMUM_HEIGHT_DP,
                                QueuePaneSettings.MAXIMUM_HEIGHT_DP,
                            ),
                        )
                    },
                    onSettled = { onQueuePaneSettled(queuePane) },
                )
                QueuePane(
                    queue = controller.queue.collectAsState().value,
                    playingId = controller.state.collectAsState().value.currentTrack?.id,
                    covers = covers,
                    onPlayIndex = controller::skipTo,
                    modifier = Modifier.fillMaxWidth().height(queuePane.heightDp.dp),
                )
            }
        }
    }
}

/**
 * キューの面の高さを変える仕切り（docs/adr/0062 決定2）。
 *
 * **掴めることを見せる。** 見た目が区切り線と同じだと、掴めると気づかれない。
 * 矢印の形を変えるのがデスクトップの作法なので、そこへ乗る。
 *
 * [onDrag] には**動いた量（dp）**を渡す。下へ引けば正、上へ引けば負。
 * 面は下にあるので、**下へ引くほど低くなる**（呼び出し側が引き算する）。
 */
@Composable
private fun QueueSplitter(onDrag: (Float) -> Unit, onSettled: () -> Unit) {
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(SPLITTER_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.N_RESIZE_CURSOR)))
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    onDrag(with(density) { delta.toDp().value })
                },
                // 覚えるのは**指を離したとき**だけ（ADR-0048 と同じ考え方）。
                onDragStopped = { onSettled() },
            ),
    )
}

/**
 * 掴める幅。**窓を伸ばす量にもこれが乗る**ので、数は
 * [QueuePaneSettings] に置いて1つにしてある。
 */
private val SPLITTER_HEIGHT = QueuePaneSettings.SPLITTER_HEIGHT_DP.dp

/**
 * 軸ごとのペインの並べ方（docs/adr/0047）。
 *
 * ```
 * アーティスト   アーティスト｜アルバム｜曲    ← 選ぶと右へ絞り込みが伝わる
 * アルバム      アルバム｜曲
 * フォルダ      フォルダ｜曲
 * ```
 *
 * **左が「入れ物」、右が「曲」。** 3つの軸で同じ形にしてある（docs/adr/0047 決定1）。
 * アーティストだけ面が1つ多いのは、入れ物（アルバム）に辿り着くまでに1段あるため。
 *
 * Android 版は画面を積んで潜るが、横に広い窓では**並べた方が戻る操作が要らない。**
 */
@Composable
private fun RowScope.BrowsePanes(
    axis: LibraryAxis,
    state: LibraryUiState.Ready,
    presenter: LibraryPresenter,
    playlistPresenter: PlaylistPresenter,
    playingId: TrackId?,
) {
    if (axis == LibraryAxis.PLAYLISTS) {
        PlaylistPanes(playlistPresenter)
        return
    }

    if (axis == LibraryAxis.FOLDERS) {
        FolderColumns(
            browse = state.folder,
            playlistPresenter = playlistPresenter,
            tracksUnder = presenter::tracksUnder,
            playingId = playingId,
            onOpen = presenter::openFolder,
            onPlayFolder = { path, shuffled -> presenter.playFolder(path, shuffled = shuffled) },
            onPlayTrack = { path, trackId -> presenter.playFolder(path, trackId) },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        return
    }

    if (axis == LibraryAxis.ARTISTS) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            ArtistList(
                artists = state.artists,
                selectedName = state.selectedArtist,
                onSelect = presenter::selectArtist,
            )
        }
        VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    }

    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        AlbumList(
            albums = state.albums,
            selectedId = state.selected?.id,
            // アーティストを選ぶまでは全件が並ぶ。何を見ているかを黙らせない。
            artist = state.selectedArtist,
            onSelect = presenter::selectAlbum,
            onPlayArtist = { shuffled ->
                state.selectedArtist?.let { presenter.playArtist(it, shuffled) }
            },
        )
    }
    VerticalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        TrackPane(
            selected = state.selected,
            playlistPresenter = playlistPresenter,
            playingId = playingId,
            onPlay = { albumId, trackId -> presenter.play(albumId, trackId) },
            onPlayAlbum = { shuffled ->
                state.selected?.let { presenter.playAlbum(it.id, shuffled) }
            },
        )
    }
}

@Composable
private fun Sidebar(
    selected: LibraryAxis,
    onSelect: (LibraryAxis) -> Unit,
    selectedTool: ToolPane?,
    onSelectTool: (ToolPane) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "NutPlayer",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 12.dp),
        )
        LibraryAxis.entries.forEach { entry ->
            SidebarItem(
                label = entry.label,
                isSelected = entry == selected && selectedTool == null,
                onClick = { onSelect(entry) },
            )
        }

        // 効果と設定は常に見える場所に置く（docs/adr/0026 と同じ考え方）。
        // **一覧の軸とは別物**なので、間を空けて下に置く。
        Spacer(Modifier.weight(1f))
        ToolPane.entries.forEach { entry ->
            SidebarItem(
                label = entry.label,
                isSelected = entry == selectedTool,
                onClick = { onSelectTool(entry) },
            )
        }
    }
}

@Composable
private fun SidebarItem(label: String, isSelected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** アーティスト。選ぶと右のアルバム一覧が絞られる（docs/adr/0047）。 */
@Composable
private fun ArtistList(
    artists: List<Artist>,
    selectedName: ArtistName?,
    onSelect: (Artist) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(artists, key = { it.name.value }) { artist ->
            ListRow(
                primary = artist.name.value,
                secondary = artist.series,
                trailing = "${artist.albumCount} アルバム ・ ${artist.trackCount} 曲",
                isSelected = artist.name == selectedName,
                onClick = { onSelect(artist) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

@Composable
private fun AlbumList(
    albums: List<Album>,
    selectedId: AlbumId?,
    artist: ArtistName?,
    onSelect: (Album) -> Unit,
    onPlayArtist: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        /*
         * **アーティストを選んでいるときだけ見出しが出る。**
         * アルバム軸では全件が並ぶので「何を再生するのか」が定まらない。
         */
        artist?.let {
            PaneHeader(
                title = it.value,
                subtitle = "${albums.size} アルバム",
                actions = {
                    if (albums.isNotEmpty()) {
                        PlayActions(
                            onPlay = { onPlayArtist(false) },
                            onShuffle = { onPlayArtist(true) },
                        )
                    }
                },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(albums, key = { it.id.value }) { album ->
                ListRow(
                    primary = album.title,
                    secondary = buildString {
                        append(album.albumArtist.value)
                        album.year?.let { append(" ・ $it") }
                    },
                    trailing = "${album.trackCount} 曲",
                    isSelected = album.id == selectedId,
                    onClick = { onSelect(album) },
                    // 説明文の「・HR」をやめてバッジにする。Android 版と同じ形。
                    isHighResolution = album.isHighResolution,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

/**
 * 左のフォルダ一覧（docs/adr/0018・
 * [ADR-0047](../../../../../../../docs/adr/0047-browse-by-artist-and-folder-on-the-desktop.md)）。
 *
 * **アルバム一覧と同じ役割**の面。並ぶのはフォルダだけで、曲は右へ回す。
 * 見出しがパンくずになっていて、**押した段へ直接戻れる。**
 */
@Composable
private fun FolderColumns(
    browse: FolderBrowse,
    playlistPresenter: PlaylistPresenter,
    tracksUnder: suspend (String) -> List<Track>,
    playingId: TrackId?,
    onOpen: (String) -> Unit,
    onPlayFolder: (String, Boolean) -> Unit,
    onPlayTrack: (String, TrackId) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (browse.columns.all { it.entries.isEmpty() }) {
        // 木が空なのは、サーバが rel_path を返していない版のとき（docs/adr/0018）。
        Box(modifier = modifier) {
            EmptyNote("フォルダの情報がありません サーバが階層を返していない可能性があります")
        }
        return
    }

    BoxWithConstraints(modifier = modifier) {
        val scrollState = rememberScrollState()

        /*
         * **横に流す指定を出し入れしない**（→ [ADR-0057](../../../../../../../docs/adr/0057-keep-the-focus-node-chain-stable-while-browsing-folders.md)）。
         *
         * `horizontalScroll` は中に `FocusTargetModifierNode` を持っている
         * （`Scrollable.kt:332`）。列の数で付けたり外したりすると、
         * **焦点を持った行の上に焦点ノードが割り込む／消える。**
         * 割り込んだノードは `Inactive` で生まれるため、祖先は `ActiveParent` のまま
         * 「焦点を持つ子」を見失い、次にどこかを押した時点で落ちる。
         *
         * そこで**常に付けておき、幅の方を自分で決める。** 収まるときは
         * 全部を足すと画面幅ちょうどになるので、流れる余地が無く見た目は変わらない。
         */
        val dividers = COLUMN_DIVIDER_WIDTH * (browse.columns.size - 1)
        val even = (maxWidth - dividers) / browse.columns.size
        val fits = even >= COLUMN_MIN_WIDTH
        val columnWidth = if (fits) even else COLUMN_MIN_WIDTH

        // **潜ったら右端を見せる。** 増えた列が画面の外だと、開いたことに気づけない。
        LaunchedEffect(browse.path, fits) {
            if (!fits) scrollState.animateScrollTo(scrollState.maxValue)
        }

        Row(modifier = Modifier.fillMaxSize().horizontalScroll(scrollState)) {
            browse.columns.forEachIndexed { index, column ->
                if (index > 0) {
                    VerticalDivider(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        thickness = COLUMN_DIVIDER_WIDTH,
                    )
                }
                FolderColumnPane(
                    column = column,
                    playlistPresenter = playlistPresenter,
                    tracksUnder = tracksUnder,
                    playingId = playingId,
                    onOpen = onOpen,
                    onPlayFolder = onPlayFolder,
                    onPlayTrack = onPlayTrack,
                    // **weight を使わない。** 横に流せる Row の中では効かない。
                    modifier = Modifier.width(columnWidth).fillMaxHeight(),
                )
            }
        }
    }
}

/** 列1つ。**同じ階層のフォルダと曲を並べる**（混在する。docs/adr/0018）。 */
@Composable
private fun FolderColumnPane(
    column: FolderColumn,
    playlistPresenter: PlaylistPresenter,
    tracksUnder: suspend (String) -> List<Track>,
    playingId: TrackId?,
    onOpen: (String) -> Unit,
    onPlayFolder: (String, Boolean) -> Unit,
    onPlayTrack: (String, TrackId) -> Unit,
    modifier: Modifier = Modifier,
) {
    /*
     * **直下の曲ではなく、配下の曲の数**（docs/adr/0058）。
     *
     * 以前は直下に曲がある列にしか「再生」を出していなかったため、
     * `ラブライブ` のようにフォルダしか無い段では**何も始められなかった。**
     * `PlayFolderUseCase` は元から配下すべてを載せるので、出す条件の方が狭かった。
     */
    val tracksUnderCount = column.entries.sumOf {
        when (it) {
            is FolderNode.Directory -> it.trackCount
            is FolderNode.Song -> 1
        }
    }
    val playlists by playlistPresenter.playlists.collectAsState()
    val scope = rememberCoroutineScope()

    Column(modifier = modifier) {
        PaneHeader(
            title = column.title,
            subtitle = "${column.entries.size} 件",
            actions = {
                // ルート（すべて）も出す。**全曲シャッフルの入口になる。**
                if (tracksUnderCount > 0) {
                    PlayActions(
                        onPlay = { onPlayFolder(column.path, false) },
                        onShuffle = { onPlayFolder(column.path, true) },
                    )
                }
            },
            trailing = {
                if (tracksUnderCount > 0) {
                    /*
                     * **「再生」と同じ集合を入れる**（docs/adr/0055 の追記）。
                     * 直下の曲だけにすると、再生した曲数と入った曲数が食い違う。
                     */
                    AddToPlaylistButton(
                        playlists = playlists,
                        newPlaylistName = column.title,
                        onAddTo = { id ->
                            scope.launch { playlistPresenter.addTracks(id, tracksUnder(column.path)) }
                        },
                        onAddToNew = { name ->
                            scope.launch { playlistPresenter.addToNew(name, tracksUnder(column.path)) }
                        },
                        label = "＋ 配下",
                    )
                }
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(column.entries, key = { entryKeyOf(it) }) { entry ->
                when (entry) {
                    is FolderNode.Directory -> ListRow(
                        primary = entry.name,
                        secondary = "フォルダ",
                        trailing = "${entry.trackCount} 曲",
                        // 開いている先を光らせる。**どこから潜ったかが列を跨いで分かる。**
                        isSelected = entry.path == column.selectedChildPath,
                        onClick = { onOpen(entry.path) },
                    )

                    is FolderNode.Song -> ListRow(
                        primary = entry.name,
                        secondary = entry.track.artist,
                        trailing = TrackText.duration(entry.track.durationSeconds),
                        isSelected = entry.track.id == playingId,
                        onClick = { onPlayTrack(column.path, entry.track.id) },
                        isHighResolution = entry.track.quality.isHighResolution,
                        trailingContent = {
                            AddToPlaylistButton(
                                playlists = playlists,
                                newPlaylistName = entry.track.title,
                                onAddTo = {
                                    playlistPresenter.addTracks(it, listOf(entry.track))
                                },
                                onAddToNew = {
                                    playlistPresenter.addToNew(it, listOf(entry.track))
                                },
                            )
                        },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

/**
 * 一覧の鍵。**フォルダと曲で名前がぶつかりうる**ので種別を混ぜる
 * （`Pile` というフォルダと `Pile.flac` は別物）。
 */
private fun entryKeyOf(entry: FolderNode): String = when (entry) {
    is FolderNode.Directory -> "d:${entry.path}"
    is FolderNode.Song -> "s:${entry.track.id.value}"
}

/** 列1つに要る最低幅。これを割ると曲名が読めなくなる。 */
private val COLUMN_MIN_WIDTH = 280.dp

/** 列の間の線。幅の計算に入れるので、引く側と同じ値を1か所に持つ。 */
private val COLUMN_DIVIDER_WIDTH = 1.dp

@Composable
private fun EmptyNote(text: String) {
    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
        )
    }
}

/** 面の見出し。**3つの軸で同じ形**にする（docs/adr/0047 決定1）。 */
@Composable
private fun PaneHeader(
    title: String,
    subtitle: String,
    /** 見出しに差す操作。「再生」「シャッフル」を置く。 */
    actions: @Composable () -> Unit = {},
    /** 見出しの右端に足すもの。プレイリストへの導線を差すのに使う。 */
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        /*
         * **件数は操作と入れ替えない。** 以前は「再生」を出すと件数が消えていて、
         * フォルダの列だけ何件あるか分からなかった。
         */
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        actions()
        trailing()
    }
}

/**
 * まとめて再生する導線（docs/adr/0058）。
 *
 * **一番下の階層まで降りなくても鳴らせるようにする。** 曲を1つ押す以外に
 * 始める手段が無いと、シャッフルに至っては始めようが無い。
 *
 * アルバム・アーティスト・フォルダで**同じ見た目・同じ並び**にする。
 * 面ごとに置き方が違うと、どこに何があるかを覚え直すことになる。
 */
@Composable
private fun PlayActions(onPlay: () -> Unit, onShuffle: () -> Unit) {
    HeaderAction(label = "再生", onClick = onPlay)
    HeaderAction(label = "シャッフル", onClick = onShuffle)
}

@Composable
private fun HeaderAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** 右のペイン。アルバムを選ぶまでは案内だけを出す。 */
@Composable
private fun TrackPane(
    selected: SelectedAlbum?,
    playlistPresenter: PlaylistPresenter,
    playingId: TrackId?,
    onPlay: (AlbumId, TrackId) -> Unit,
    onPlayAlbum: (Boolean) -> Unit,
) {
    if (selected == null) {
        EmptyNote("アルバムを選ぶと曲が並びます")
        return
    }

    // **プレイリストへの導線をここに出す**（docs/adr/0055 の追記）。
    val playlists by playlistPresenter.playlists.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        PaneHeader(
            title = selected.title,
            subtitle = "${selected.tracks.size} 曲",
            actions = {
                // **1曲目を押させない。** 曲を選ばずに始める道を用意する。
                if (selected.tracks.isNotEmpty()) {
                    PlayActions(
                        onPlay = { onPlayAlbum(false) },
                        onShuffle = { onPlayAlbum(true) },
                    )
                }
            },
            trailing = {
                // アルバムまるごと。**曲を1つずつ入れさせない。**
                AddToPlaylistButton(
                    playlists = playlists,
                    newPlaylistName = selected.title,
                    onAddTo = { playlistPresenter.addTracks(it, selected.tracks) },
                    onAddToNew = { playlistPresenter.addToNew(it, selected.tracks) },
                    label = "＋ 全曲",
                )
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(selected.tracks, key = { it.id.value }) { track ->
                TrackRow(
                    track = track,
                    isPlaying = track.id == playingId,
                    onClick = { onPlay(selected.id, track.id) },
                    trailingContent = {
                        AddToPlaylistButton(
                            playlists = playlists,
                            newPlaylistName = track.title,
                            onAddTo = { playlistPresenter.addTracks(it, listOf(track)) },
                            onAddToNew = { playlistPresenter.addToNew(it, listOf(track)) },
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: Track,
    isPlaying: Boolean,
    onClick: () -> Unit,
    trailingContent: @Composable () -> Unit = {},
) {
    ListRow(
        primary = "${track.trackNumber?.toString().orEmpty().padStart(2)}  ${track.title}",
        secondary = track.artist,
        trailing = TrackText.duration(track.durationSeconds),
        isSelected = isPlaying,
        onClick = onClick,
        isHighResolution = track.quality.isHighResolution,
        trailingContent = trailingContent,
    )
}

/** 一覧の1行。高密度に詰めるので、行の高さはテキストと余白だけで決める。 */
@Composable
private fun ListRow(
    primary: String,
    secondary: String,
    trailing: String,
    isSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
    /** 音源がハイレゾなら HR を出す。**出力がハイレゾかは別**（再生バーが出す）。 */
    isHighResolution: Boolean = false,
    /** 行の右端に足すもの。プレイリストへの導線を差すのに使う。 */
    trailingContent: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.background
                },
            )
            .let { if (onClick == null) it else it.clickable(onClick = onClick) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = primary,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = secondary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 曲名の伸び縮みに関わらず、長さの手前の定位置に出す（Android 版と同じ並び）。
        if (isHighResolution) {
            HighResBadge(modifier = Modifier.padding(end = 8.dp))
        }
        Text(
            text = trailing,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        trailingContent()
    }
}
