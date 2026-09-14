package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.folder.FolderNode
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ObserveFolderUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayFolderUseCase
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.mapper.TrackDomainMapper
import com.mixednuts.nutplayer.repository.ServerLibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.random.Random

/**
 * **アーティストとフォルダの経路**を実データで確かめる（docs/adr/0047）。
 *
 * ```
 * ./gradlew :desktopApp:probeLibrary
 * ```
 *
 * 保存済みのセッションを使う（先に `probeServer` でログインしておく）。
 *
 * **合成クリックで画面を触る検証はしない**（docs/adr/0040 決定8）。
 * 画面が呼ぶのと同じ UseCase をここから叩く。
 *
 * **音は鳴らさない。** 再生の口は記録するだけの実装に差し替えてあるので、
 * 「フォルダを押したら何がキューに載るか」だけを見る。
 */
object LibraryProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        runBlocking { probe() }
    }

    private suspend fun probe() {
        val settings = DesktopSettingsStore()
        val sessionStore = DesktopSessionStore()

        if (settings.readServerBaseUrl().isBlank() || !sessionStore.hasSession()) {
            error("先に probeServer でログインしておくこと")
        }
        println("接続先: ${settings.readServerBaseUrl()}")

        val network = DesktopNetwork(
            serverUrls = settings,
            sessionStore = sessionStore,
            onSessionLost = object : SessionLostNotifier {
                override fun notifySessionLost() = println("  !! セッションが失われた")
            },
        )

        val library: LibraryRepository = ServerLibraryRepository(
            api = network.api,
            mapper = TrackDomainMapper(),
            errorMapper = network.errorMapper,
        )

        println("--- 同期 ---")
        when (val result = library.sync()) {
            is AppResult.Failure -> {
                println("  失敗: ${result.error}")
                return
            }

            is AppResult.Success -> println("  ${result.value.updatedCount} 件")
        }

        reportPathCoverage(library)
        reportArtistFilter(library)
        reportFolderTree(library)
        reportFolderPlayback(library)
    }

    /**
     * **フォルダ軸はこれが無いと成立しない。**
     *
     * `rel_path` はサーバが未対応の版では null になる（docs/adr/0018）。
     * 何件欠けているかを先に出す。木が空だったときにここを見れば切り分けが済む。
     */
    private suspend fun reportPathCoverage(library: LibraryRepository) {
        val all = library.observeAllTracks().first()
        val missing = all.count { it.relativePath.isNullOrBlank() }

        println("--- rel_path ---")
        println("  ${all.size - missing} / ${all.size} 件が階層を持つ")
        if (missing > 0) println("  !! $missing 件が rel_path を持たない（木に載らない）")
    }

    /** アーティストで絞ると、そのアーティストのアルバムだけが並ぶか。 */
    private suspend fun reportArtistFilter(library: LibraryRepository) {
        println("--- アーティストで絞る ---")

        val artists = library.observeArtists().first()
        val all = library.observeAlbums(AlbumFilter.All).first()
        println("  アーティスト ${artists.size} 名 / 全アルバム ${all.size} 件")

        val target = artists.maxByOrNull { it.albumCount } ?: run {
            println("  !! アーティストが居ない")
            return
        }

        val filtered = library.observeAlbums(AlbumFilter.ByArtist(target.name)).first()
        val strays = filtered.filterNot { it.albumArtist == target.name }

        println("  ${target.name.value}: ${filtered.size} 件（一覧の申告 ${target.albumCount} 件）")
        when {
            strays.isNotEmpty() -> println("  !! 別のアーティストが ${strays.size} 件混じっている")
            filtered.size != target.albumCount -> println("  !! 件数が一覧の申告と合わない")
            filtered.size == all.size -> println("  !! 絞れていない（全件と同じ）")
            else -> println("  絞れている")
        }
    }

    /** 木が組めているか。**ルートから潜って、数が合うか**を見る。 */
    private suspend fun reportFolderTree(library: LibraryRepository) {
        println("--- フォルダの木 ---")

        val tree = ObserveFolderUseCase(library)().first()
        if (tree.isEmpty) {
            println("  !! 木が空。rel_path が無い可能性が高い")
            return
        }

        val root = tree.childrenOf("")
        println(
            "  ルート直下: フォルダ ${root.count { it is FolderNode.Directory }} 件 /" +
                " 曲 ${root.count { it is FolderNode.Song }} 件",
        )

        // 最も曲数の多い枝を辿る。**深い階層まで組めているか**を見たい。
        descend(tree, path = "", depth = 0)
    }

    private tailrec fun descend(
        tree: com.mixednuts.nutplayer.domain.folder.FolderTree,
        path: String,
        depth: Int,
    ) {
        if (depth >= MAX_DEPTH) return

        val directories = tree.childrenOf(path).filterIsInstance<FolderNode.Directory>()
        val next = directories.maxByOrNull { it.trackCount } ?: return

        val children = tree.childrenOf(next.path)
        println(
            "  ${"  ".repeat(depth)}${next.path}" +
                "  直下 ${children.size} 件 / 配下 ${tree.tracksUnder(next.path).size} 曲" +
                if (next.trackCount != tree.tracksUnder(next.path).size) "  !! 申告と不一致" else "",
        )
        return descend(tree, next.path, depth + 1)
    }

    /**
     * フォルダを押したときに**何がキューへ載るか**。
     *
     * 音は鳴らさない。載る中身と開始位置だけを見る。
     */
    private suspend fun reportFolderPlayback(library: LibraryRepository) {
        println("--- フォルダから再生 ---")

        val tree = ObserveFolderUseCase(library)().first()
        val target = deepestBranch(tree, path = "", depth = 0) ?: run {
            println("  !! 辿れるフォルダが無い")
            return
        }

        val recorder = RecordingController()
        val playFolder = PlayFolderUseCase(library, QueueStarter(recorder, Random(SEED)))

        // フォルダごと再生。
        when (val result = playFolder(target)) {
            is AppResult.Failure -> println("  !! フォルダの再生に失敗: ${result.error}")
            is AppResult.Success -> {
                val expected = tree.tracksUnder(target)
                println("  $target → ${recorder.tracks.size} 曲 / 開始 ${recorder.startIndex} 番目")
                if (recorder.tracks.size != expected.size) {
                    println("  !! 配下の曲数 ${expected.size} と合わない")
                }
                if (recorder.startIndex != 0) println("  !! 先頭から始まっていない")
            }
        }

        // 曲を押した場合。**その曲から始まり、後ろが続く**こと。
        val songs = tree.childrenOf(target).filterIsInstance<FolderNode.Song>()
        val pick = songs.getOrNull(songs.size / 2) ?: run {
            println("  （直下に曲が無いので、曲を押した場合は確かめられない）")
            return
        }

        val fromTrack = RecordingController()
        PlayFolderUseCase(library, QueueStarter(fromTrack, Random(SEED)))(target, startAt = pick.track.id)

        val at = fromTrack.tracks.getOrNull(fromTrack.startIndex)
        println("  ${pick.name} から → 開始 ${fromTrack.startIndex} 番目 / ${at?.title}")
        if (at?.id != pick.track.id) println("  !! 押した曲から始まっていない")
        if (fromTrack.tracks.size <= 1) println("  !! 1曲しか載っていない（続きが鳴らない）")
    }

    /** 一番深くまで潜れる枝の末端。曲を直接持つところまで降りる。 */
    private tailrec fun deepestBranch(
        tree: com.mixednuts.nutplayer.domain.folder.FolderTree,
        path: String,
        depth: Int,
    ): String? {
        if (depth >= MAX_DEPTH) return path.takeIf { it.isNotEmpty() }

        val next = tree.childrenOf(path)
            .filterIsInstance<FolderNode.Directory>()
            .maxByOrNull { it.trackCount }
            ?: return path.takeIf { it.isNotEmpty() }

        return deepestBranch(tree, next.path, depth + 1)
    }

    /**
     * キューに載ったものを控えるだけの再生口。
     *
     * **音を鳴らさずに経路を確かめる**ため（docs/adr/0047）。
     * 実機のデバイスを掴まないので、検証の後始末も要らない。
     */
    private class RecordingController : PlaybackController {

        private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
        override val state: StateFlow<PlaybackState> = _state.asStateFlow()

        private val _queue = MutableStateFlow(PlaybackQueue.Empty)
        override val queue: StateFlow<PlaybackQueue> = _queue.asStateFlow()

        private val _mode = MutableStateFlow(PlaybackMode.Default)
        override val mode: StateFlow<PlaybackMode> = _mode.asStateFlow()

        val tracks: List<Track> get() = _queue.value.tracks
        val startIndex: Int get() = _queue.value.currentIndex

        override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
            _queue.value = PlaybackQueue(tracks = tracks, currentIndex = startIndex)
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun skipTo(index: Int) {
            if (index in _queue.value.tracks.indices) {
                _queue.value = _queue.value.copy(currentIndex = index)
            }
        }

        override fun setMode(mode: PlaybackMode) {
            _mode.value = mode
        }

        override suspend fun stopAndClear() {
            _queue.value = PlaybackQueue.Empty
        }
    }

    /** 潜る深さの上限。実測で4階層（docs/adr/0018）。 */
    private const val MAX_DEPTH = 4

    /** シャッフルは使わないが、`QueueStarter` が Random を要求するので固定値を渡す。 */
    private const val SEED = 0
}
