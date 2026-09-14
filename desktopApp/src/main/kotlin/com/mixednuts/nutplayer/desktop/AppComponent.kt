package com.mixednuts.nutplayer.desktop

import com.mixednuts.nutplayer.desktop.audio.DesktopPlayer
import com.mixednuts.nutplayer.desktop.audio.HttpAudioSourceFactory
import com.mixednuts.nutplayer.desktop.audio.OutputControl
import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.audio.VolumeControl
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
import com.mixednuts.nutplayer.desktop.update.DesktopAppUpdateRepository
import com.mixednuts.nutplayer.desktop.update.InstallerDownload
import com.mixednuts.nutplayer.desktop.update.InstallerLauncher
import com.mixednuts.nutplayer.desktop.update.UpdatePresenter
import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.ui.library.LibraryPresenter
import com.mixednuts.nutplayer.desktop.ui.login.LoginPresenter
import com.mixednuts.nutplayer.desktop.ui.effect.EffectPresenter
import com.mixednuts.nutplayer.desktop.ui.root.RootPresenter
import com.mixednuts.nutplayer.desktop.ui.settings.SettingsPresenter
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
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

    private val library: LibraryRepository = ServerLibraryRepository(
        api = network.api,
        mapper = TrackDomainMapper(),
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

    private val audioSources: AudioSourceFactory = HttpAudioSourceFactory(
        client = network.streamingClient,
        serverUrls = settings,
        cache = audioCache,
    )

    private val player = DesktopPlayer(
        sources = audioSources,
        // 起動のたびに全開へ戻さない（docs/adr/0048）。
        initialVolume = settings.playbackVolume,
        // 前回選んだ機器と方式を引き継ぐ（docs/adr/0049）。
        initialOutput = settings.outputSettings,
        // 効果も引き継ぐ（docs/adr/0051）。
        initialEffects = settings.effects,
    )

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
    )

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
        library = library,
        logOut = logOut,
        sessionStore = sessionStore,
        readServerUrl = settings::readServerBaseUrl,
        scope = scope,
    )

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
        // 手で取り込み直す口（docs/adr/0061）。Android 版と同じユースケースを通す。
        syncLibrary = SyncLibraryUseCase(library),
        library = library,
        scope = scope,
    )

    /**
     * 更新（docs/adr/0054）。
     *
     * **アプリを終わらせる手は外から渡す。** ここで `exitProcess` を呼ぶと
     * 再生中のデバイスを閉じずに落ちる。`Main` が窓を畳む経路へ繋ぐ。
     */
    fun updatePresenter(quit: () -> Unit): UpdatePresenter = UpdatePresenter(
        repository = DesktopAppUpdateRepository(network.api, network.errorMapper),
        download = InstallerDownload(
            client = network.streamingClient,
            // **保存済みの値を都度読む。** 接続先は設定画面から変えられる。
            serverBaseUrl = { settings.settings.value.serverBaseUrl },
            directory = DesktopStorage.directory.resolve(UPDATE_DIRECTORY),
        ),
        launcher = InstallerLauncher(quit),
        scope = scope,
    )

    /** 再生の起点。**アルバムからもフォルダからも同じものを通す**（docs/adr/0047）。 */
    private val queueStarter = QueueStarter(controller, Random.Default)

    /**
     * プレイリスト（docs/adr/0055）。
     *
     * **保持だけが Windows 固有**で、照合もユースケースも `shared` のまま使う。
     * つまり Android 版が書き出した M3U を、同じ規則で取り込む。
     */
    private val playlists: PlaylistRepository = DesktopPlaylistRepository(
        store = PlaylistStore(),
        tracks = library.observeAllTracks(),
    )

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
    }

    private companion object {

        /** 落とした音源の置き場。`%LOCALAPPDATA%\NutPlayer\audio`。 */
        const val AUDIO_CACHE_DIRECTORY = "audio"

        const val VERBOSE_ENV = "NUTPLAYER_VERBOSE"

        /** 落としたインストーラの置き場。`%LOCALAPPDATA%\NutPlayer\update`。 */
        const val UPDATE_DIRECTORY = "update"
    }
}
