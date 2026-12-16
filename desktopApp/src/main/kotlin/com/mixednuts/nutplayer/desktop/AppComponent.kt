package com.mixednuts.nutplayer.desktop

import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.log.LogFiles
import com.mixednuts.nutplayer.desktop.log.Milestone
import com.mixednuts.nutplayer.desktop.audio.DesktopPlayer
import com.mixednuts.nutplayer.desktop.audio.HttpAudioSourceFactory
import com.mixednuts.nutplayer.desktop.audio.OfflineAudioSourceFactory
import com.mixednuts.nutplayer.desktop.audio.OutputControl
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.openfile.OpenFilePlayer
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
import com.mixednuts.nutplayer.desktop.data.CacheKeyStore
import com.mixednuts.nutplayer.desktop.data.DesktopScanIndexStore
import com.mixednuts.nutplayer.desktop.data.LibraryParts
import com.mixednuts.nutplayer.desktop.data.LibrarySourceSwitch
import com.mixednuts.nutplayer.desktop.data.DesktopNetwork
import com.mixednuts.nutplayer.desktop.data.DesktopSessionStore
import com.mixednuts.nutplayer.desktop.data.DesktopSettingsStore
import com.mixednuts.nutplayer.desktop.data.DesktopStorage
import com.mixednuts.nutplayer.desktop.data.DesktopDocumentGateway
import com.mixednuts.nutplayer.desktop.data.DesktopPlaylistRepository
import com.mixednuts.nutplayer.desktop.data.DesktopStreamUrlResolver
import com.mixednuts.nutplayer.desktop.data.PlaylistStore
import com.mixednuts.nutplayer.desktop.data.QueuePaneSettings
import com.mixednuts.nutplayer.desktop.data.WindowSizeSettings
import com.mixednuts.nutplayer.desktop.image.CoverLoader
import com.mixednuts.nutplayer.desktop.image.LocalCoverSource
import com.mixednuts.nutplayer.desktop.ui.playlist.PlaylistPresenter
import com.mixednuts.nutplayer.domain.m3u.M3uCharset
import com.mixednuts.nutplayer.domain.m3u.M3uParser
import com.mixednuts.nutplayer.domain.m3u.M3uWriter
import com.mixednuts.nutplayer.domain.playlist.TrackMatcher
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.usecase.ExportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ImportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayPlaylistUseCase
import com.mixednuts.nutplayer.desktop.update.InstallerDownload
import com.mixednuts.nutplayer.desktop.update.InstallerLauncher
import com.mixednuts.nutplayer.desktop.update.UpdatePresenter
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.stream.CacheCipher
import com.mixednuts.nutplayer.desktop.ui.library.LibraryPresenter
import com.mixednuts.nutplayer.desktop.ui.login.LoginPresenter
import com.mixednuts.nutplayer.desktop.ui.effect.EffectPresenter
import com.mixednuts.nutplayer.desktop.ui.root.RootPresenter
import com.mixednuts.nutplayer.desktop.ui.settings.SettingsPresenter
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.model.AppPlatform
import com.mixednuts.nutplayer.update.GitHubAppUpdateRepository
import com.mixednuts.nutplayer.local.LocalLibraryRepository
import com.mixednuts.nutplayer.local.LocalLibraryScanner
import com.mixednuts.nutplayer.local.PathAudioFileWalker
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.QueueStarter
import com.mixednuts.nutplayer.domain.repository.AuthRepository
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.usecase.ObserveAlbumsUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveArtistsUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveFolderUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayAlbumUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayArtistUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayFolderUseCase
import com.mixednuts.nutplayer.domain.usecase.SyncLibraryUseCase
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.mapper.TrackDomainMapper
import com.mixednuts.nutplayer.remote.mapper.UserDtoMapper
import com.mixednuts.nutplayer.repository.AuthRepositoryImpl
import com.mixednuts.nutplayer.repository.ServerLibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * 依存を組み立てる唯一の場所（コンポジションルート）。
 *
 * Hilt は Android 専用なので desktop では使わない（docs/adr/0033 決定4）。
 * 実行時に解決するサービスロケータも置かず、**コンストラクタを手で繋ぐ**。
 * 依存の取り違えはコンパイル時に落ちる。
 *
 * `shared` 側のクラスに付いている `@Inject` はここでは何もしない。
 * Android 側で Hilt が読む注釈がそのまま残っているだけで、害はない。
 *
 * ## 何を差してあるか
 *
 * | | 実装 |
 * |---|---|
 * | [AuthRepository] | `shared` の `AuthRepositoryImpl`（Android 版と同一） |
 * | [LibraryRepository] | `shared` の `ServerLibraryRepository`（メモリ保持。Room を持たない） |
 * | [AudioSourceFactory] | [HttpAudioSourceFactory]（HTTP Range で食わせる。→ ADR-0043） |
 * | [PlaybackController] | [DesktopPlayer]（miniaudio + FFM） |
 */
class AppComponent(private val scope: CoroutineScope) : AutoCloseable {

    private val settings = DesktopSettingsStore()

    /**
     * **設定が読めた時点で記録の組を決める**（docs/adr/0082 決定2・5）。
     *
     * `Main` が書いた起動の行はここまで溜まっていて、ここで流れる。
     * **この行より前に置かない。** [settings] より先に走ると既定へ落ちる。
     */
    init {
        Log.decide(settings.logDetail)
        Log.debug("LOG [level=${settings.logDetail.label}, file=${Log.currentFile}]")
    }

    private val startedAt: Instant = Instant.now()

    private val sessionStore = DesktopSessionStore()

    private val network = DesktopNetwork(
        serverUrls = settings,
        sessionStore = sessionStore,
        // リフレッシュに失敗したときの通知。**握り潰さない。**
        // RootPresenter が session を購読しているので、画面はそちらで戻る。
        onSessionLost = object : SessionLostNotifier {
            override fun notifySessionLost() = Unit
        },
        verbose = System.getenv(VERBOSE_ENV) != null,
    )

    private val auth: AuthRepository = AuthRepositoryImpl(
        authApi = network.authApi,
        sessionStore = sessionStore,
        userMapper = UserDtoMapper(),
        errorMapper = network.errorMapper,
    )

    /**
     * 落とした音源の置き場（docs/adr/0045）。
     *
     * 上限は**設定を毎回読み直す。** 変えたその場で効かせるため
     * （docs/adr/0046。Android 版は Media3 の都合で次回起動から）。
     */
    private val audioCache = AudioCache(
        directory = DesktopStorage.directory.resolve(AUDIO_CACHE_DIRECTORY),
        limit = settings::audioCacheLimitBytes,
    )

    /**
     * 置き場の鍵（docs/adr/0069 決定3）。
     *
     * **作り直されたら手元のキャッシュは読めない。** 古い鍵で暗号化されているので、
     * 新しい鍵で復号すると**雑音が鳴る**（落ちない）。捨てる方が速い。
     */
    private val cacheKey = CacheKeyStore().loadOrCreate().also {
        if (it.isFresh) {
            val dropped = audioCache.clear()
            if (dropped.deletedCount > 0) {
                Log.warn("CACHE [鍵が変わったので ${dropped.deletedCount} 件を捨てた]")
            }
        }
    }

    private val cacheCipher = CacheCipher(cacheKey.secret)

    /**
     * 出所（docs/adr/0070 決定1）。**起動時にどちらか一方だけを組み立てる。**
     *
     * まだ選んでいなければオンラインの部品で仮に組む。
     * 画面には選択画面が出るので、この部品は使われないまま差し替わる。
     *
     * **[audioCache] と [cacheCipher] より後ろに置くこと。**
     * Kotlin は宣言順に初期化するので、前に置くと `onlineParts()` が
     * まだ `null` のそれらを掴む。**コンパイルは通り、起動した瞬間に落ちる。**
     */
    private val sourceSwitch = LibrarySourceSwitch(
        partsFor(settings.librarySource ?: LibrarySource.Online),
    )

    private val library: LibraryRepository get() = sourceSwitch.library

    /**
     * 出所ごとの部品を組む（docs/adr/0070 決定1・2）。
     *
     * **ここだけが「オンラインかオフラインか」を知っている。**
     * 再生エンジンも画面も、差し替えの器（[LibrarySourceSwitch]）越しに見る。
     */
    private fun partsFor(source: LibrarySource): LibraryParts {
        /*
         * **出所が決まったことは標準でも残す**（docs/adr/0082 決定4）。
         * ここが思っているのと違うと、ライブラリも再生も丸ごと別物を見ることになる。
         * 曲数はこの時点では分からない（読むのは `suspend`）ので書かない。
         */
        Log.milestone(
            Milestone.LIBRARY,
            when (source) {
                LibrarySource.Online -> "LIBRARY [source=online]"
                is LibrarySource.Offline -> "LIBRARY [source=offline, root=${source.root}]"
            },
        )

        return when (source) {
            LibrarySource.Online -> onlineParts()
            is LibrarySource.Offline -> offlineParts(source)
        }
    }

    private fun onlineParts(): LibraryParts {
        val library = ServerLibraryRepository(
            api = network.api,
            mapper = TrackDomainMapper(),
            errorMapper = network.errorMapper,
        )
        return LibraryParts(
            library = library,
            // 落とした音源は暗号化した置き場へ（docs/adr/0069）。
            audioSources = HttpAudioSourceFactory(
                client = network.streamingClient,
                serverUrls = settings,
                cache = audioCache,
                cipher = cacheCipher,
            ),
            playlists = DesktopPlaylistRepository(
                store = PlaylistStore(fileName = PlaylistStore.ONLINE_FILE_NAME),
                tracks = library.observeAllTracks(),
            ),
        )
    }

    /**
     * 手元の音源（docs/adr/0070）。
     *
     * **通信もキャッシュも使わない。** 音源はもともと手元にあるので、
     * 落としてくる経路も暗号化した置き場も要らない。
     */
    private fun offlineParts(source: LibrarySource.Offline): LibraryParts {
        val root = Path.of(source.root)
        val library = LocalLibraryRepository(
            // 歩き方はファイルシステム（docs/adr/0076 決定3）。
            // Android は SAF なので、ここだけが platform ごとに違う。
            walker = PathAudioFileWalker(root, LocalLibraryScanner.DEFAULT_EXTENSIONS),
            indexKey = root.toString(),
            // 歩くのは毎回、読むのは変わった分だけ（docs/adr/0070 決定9）。
            index = DesktopScanIndexStore(),
        )
        return LibraryParts(
            library = library,
            audioSources = OfflineAudioSourceFactory(root),
            playlists = DesktopPlaylistRepository(
                // **入れ物を分ける**（docs/adr/0070 決定2）。id の作り方が違う。
                store = PlaylistStore(fileName = PlaylistStore.OFFLINE_FILE_NAME),
                tracks = library.observeAllTracks(),
            ),
        )
    }

    /**
     * 外から開かれた1曲（docs/adr/0079）。
     *
     * **[player] より前に宣言する。** あちらが `wrap` した工場を受け取るので、
     * 後ろに置くと `null` を掴む（`sourceSwitch` と同じ罠）。
     * 再生の指示先は `{ player }` で遅らせて渡す。
     *
     * **型を明示する。** 省くと Kotlin の推論が
     * `openFiles` → `player` → `openFiles` を辿って
     * 「Type checking has run into a recursive problem」で落ちる。
     */
    val openFiles: OpenFilePlayer = OpenFilePlayer(controller = { player })

    private val player = DesktopPlayer(
        /*
         * **単発を先に見る工場を被せる**（docs/adr/0079 決定4）。
         * `OfflineAudioSourceFactory` は根からの相対パスで解決するので、
         * 後に回すと根の下に無い単発を解決しようとして失敗する。
         */
        sources = openFiles.wrap(sourceSwitch.audioSources),
        // 起動のたびに全開へ戻さない（docs/adr/0048）。
        initialVolume = settings.playbackVolume,
        // 前回選んだ機器と方式を引き継ぐ（docs/adr/0049）。
        initialOutput = settings.outputSettings,
        // 効果も引き継ぐ（docs/adr/0051）。
        initialEffects = settings.effects,
        // 壊れていた曲を捨てて落とし直す（docs/adr/0073 決定2）。
        discardCache = audioCache::discard,
    )

    /** 音源が読めなかったときの知らせ（docs/adr/0073 決定3）。 */
    val playbackNotice get() = player.playbackNotice

    /**
     * 外から開かれた音源を鳴らせなかったときの知らせ（docs/adr/0079 決定9）。
     *
     * **黙って何も起きないのが一番悪い。** 外から開いた人はアプリの中に
     * 入っていないので、何が起きなかったのかを推測できない。
     */
    val openFileNotice get() = openFiles.notice

    val controller: PlaybackController get() = player

    val volumeControl: VolumeControl get() = player

    val outputControl: OutputControl get() = player

    val effectPresenter = EffectPresenter(player)

    /** 効果を覚える（docs/adr/0051）。つまみを離したときに呼ぶ。 */
    fun rememberEffects() {
        settings.setEffects(player.effects.value)
    }

    /** 選んだ出力を覚える（docs/adr/0049）。選んだ瞬間なので都度書いてよい。 */
    fun selectOutput(output: OutputSettings) {
        player.selectOutput(output)
        settings.setOutputSettings(output)
    }

    /**
     * 音量を覚える。**つまみを離したときに呼ぶ。**
     * 動かしている最中に書くと、1回の操作でファイルを何十回も書くことになる。
     */
    fun rememberVolume() {
        settings.setPlaybackVolume(player.volume.value)
    }

    val savedServerUrl: String get() = settings.settings.value.serverBaseUrl

    /** 前回選んだ音源の置き場（docs/adr/0070 決定5）。**未設定なら空。** */
    val savedOfflineRoot: String get() = settings.offlineRoot

    /** いま見ている出所。設定の面が出す。 */
    val currentSource: LibrarySource? get() = settings.librarySource

    /**
     * ジャケットの取得（docs/adr/0062 決定6）。
     *
     * 認証付きの口を使い回す。`/api/v1/cover` は素の要求に 401 を返す。
     */
    val covers = CoverLoader(
        client = network.streamingClient,
        // **保存済みの値を都度読む。** 接続先は設定画面から変えられる。
        serverBaseUrl = { settings.settings.value.serverBaseUrl },
        scope = scope,
        // オフラインのときだけ手元から取る（docs/adr/0070 決定8）。
        localSource = { localCovers },
    )

    /**
     * オフラインの絵の出どころ（docs/adr/0070 決定8）。
     *
     * **オンラインでは null。** そのとき `CoverLoader` はサーバへ取りに行く。
     */
    private val localCovers: LocalCoverSource?
        get() = (settings.librarySource as? LibrarySource.Offline)
            ?.takeIf { it.isConfigured }
            ?.let { LocalCoverSource(root = Path.of(it.root), library = library) }

    /** キューの面の前回の出し方（docs/adr/0062 決定2）。 */
    val savedQueuePane: QueuePaneSettings get() = settings.queuePane

    /** 前回の窓の大きさ（docs/adr/0065 決定2）。**画面へ収まるかは `Main` が見る。** */
    val savedWindowSize: WindowSizeSettings get() = settings.windowSize

    /** 窓を閉じるときに1回だけ呼ぶ（docs/adr/0065 決定4）。 */
    fun rememberWindowSize(size: WindowSizeSettings) {
        settings.setWindowSize(size)
    }

    /** 開閉したときと、仕切りから指を離したときに呼ぶ。 */
    fun rememberQueuePane(pane: QueuePaneSettings) {
        settings.setQueuePane(pane)
    }

    /**
     * ログアウト（docs/adr/0056）。
     *
     * **Android 版と同じものを通す。** 再生停止・トークン破棄・曲目破棄が
     * ひとまとまりになっていて、止め忘れが起きない。
     */
    private val logOut = LogOutUseCase(
        authRepository = auth,
        libraryRepository = library,
        playbackController = player,
    )

    val rootPresenter = RootPresenter(
        auth = auth,
        // **都度読む。** 出所を変えると中身が入れ替わる。
        library = { library },
        logOut = logOut,
        sessionStore = sessionStore,
        readServerUrl = settings::readServerBaseUrl,
        readLibrarySource = { settings.librarySource },
        onSourceChosen = ::applySource,
        // **ログアウトではない。** トークンは捨てずに再生だけ止める（docs/adr/0070 決定5）。
        stopPlayback = player::stopAndClear,
        // 外から開かれた1曲（docs/adr/0080 決定3）。**画面も送るのは presenter の仕事。**
        // **整えると鳴らすが割れている**（docs/adr/0084 決定3）。
        oneOff = openFiles,
        scope = scope,
    )

    /**
     * 出所を保存して組み替える（docs/adr/0070 決定1・5）。
     *
     * **順序を守る。** 先に保存しないと、組み替えた後の
     * `readLibrarySource()` が古い値を返して元へ戻る。
     */
    private suspend fun applySource(source: LibrarySource) {
        settings.setLibrarySource(source)
        sourceSwitch.current.library.clearCache()
        sourceSwitch.replaceWith(partsFor(source))
    }

    val loginPresenter = LoginPresenter(
        auth = auth,
        saveServerUrl = settings::setServerBaseUrl,
        scope = scope,
        onSignedIn = rootPresenter::onSignedIn,
    )

    val settingsPresenter = SettingsPresenter(
        settings = settings,
        cache = audioCache,
        // ログアウトの後にログイン画面へ戻すのは root の仕事（docs/adr/0056）。
        sessionEnder = rootPresenter,
        // 出所の切り替えも同じ（docs/adr/0070 決定5）。**行き先を1つに保つ。**
        sourceSwitcher = rootPresenter,
        // 手で取り込み直す口（docs/adr/0061）。Android 版と同じユースケースを通す。
        syncLibrary = SyncLibraryUseCase(library),
        library = library,
        // 記録の置き場（docs/adr/0082 決定7）。**画面から開けるようにする。**
        logDirectory = DesktopStorage.directory.resolve(LogFiles.DIRECTORY),
        scope = scope,
    )

    /**
     * 更新（docs/adr/0054、経路は docs/adr/0075 決定5）。
     *
     * **アプリを終わらせる手は外から渡す。** ここで `exitProcess` を呼ぶと
     * 再生中のデバイスを閉じずに落ちる。`Main` が窓を畳む経路へ繋ぐ。
     *
     * **素のクライアントを差す**（`network.updateClient`）。
     * 認証付きを渡すと NutStream のトークンが GitHub へ飛ぶ（docs/adr/0075 決定6）。
     */
    fun updatePresenter(quit: () -> Unit): UpdatePresenter = UpdatePresenter(
        repository = GitHubAppUpdateRepository(
            api = network.gitHubReleaseApi,
            platform = AppPlatform.WINDOWS,
            fetchText = { url -> fetchUpdateText(url) },
        ),
        download = InstallerDownload(
            client = network.updateClient,
            directory = DesktopStorage.directory.resolve(UPDATE_DIRECTORY),
        ),
        launcher = InstallerLauncher(quit),
        scope = scope,
    )

    /**
     * `SHA256SUMS` を読む（docs/adr/0075 決定8）。
     *
     * **取れなくても更新は進める。** 上げ忘れた版で誰も更新できなくなるより、
     * 照合を省くほうがまだよい（大きさの確認は残る）。
     */
    private suspend fun fetchUpdateText(url: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).build()
                network.updateClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                }
            }.getOrNull()
        }

    /** 再生の起点。**アルバムからもフォルダからも同じものを通す**（docs/adr/0047）。 */
    private val queueStarter = QueueStarter(controller, Random.Default)

    /**
     * プレイリスト（docs/adr/0055）。
     *
     * **保持だけが Windows 固有**で、照合もユースケースも `shared` のまま使う。
     * つまり Android 版が書き出した M3U を、同じ規則で取り込む。
     */
    private val playlists: PlaylistRepository get() = sourceSwitch.playlists

    private val documents = DesktopDocumentGateway()

    val playlistPresenter = PlaylistPresenter(
        repository = playlists,
        importPlaylist = ImportPlaylistUseCase(
            gateway = documents,
            charset = M3uCharset(),
            parser = M3uParser(),
            matcher = TrackMatcher(),
            libraryRepository = library,
            playlistRepository = playlists,
        ),
        exportPlaylist = ExportPlaylistUseCase(
            gateway = documents,
            charset = M3uCharset(),
            writer = M3uWriter(),
            repository = playlists,
            streamUrls = DesktopStreamUrlResolver { settings.settings.value.serverBaseUrl },
        ),
        playPlaylist = PlayPlaylistUseCase(playlists, queueStarter),
        scope = scope,
    )

    val libraryPresenter = LibraryPresenter(
        observeArtists = ObserveArtistsUseCase(library),
        observeAlbums = ObserveAlbumsUseCase(library),
        observeFolder = ObserveFolderUseCase(library),
        library = library,
        playAlbumUseCase = PlayAlbumUseCase(library, queueStarter),
        playArtistUseCase = PlayArtistUseCase(library, queueStarter),
        playFolderUseCase = PlayFolderUseCase(library, queueStarter),
        scope = scope,
    )

    override fun close() {
        player.close()

        /*
         * **最後に記録を閉じる**（docs/adr/0082 決定3）。
         * 再生を畳む前に閉じると、デバイスを手放すときの行が落ちる。
         */
        Log.milestone(
            Milestone.SHUTDOWN,
            "終了しました。SESSION [uptime=${Duration.between(startedAt, Instant.now()).toMinutes()}分]",
        )
        Log.close()
    }

    private companion object {

        /** 落とした音源の置き場。`%LOCALAPPDATA%\NutPlayer\audio`。 */
        const val AUDIO_CACHE_DIRECTORY = "audio"

        const val VERBOSE_ENV = "NUTPLAYER_VERBOSE"

        /** 落としたインストーラの置き場。`%LOCALAPPDATA%\NutPlayer\update`。 */
        const val UPDATE_DIRECTORY = "update"
    }
}
