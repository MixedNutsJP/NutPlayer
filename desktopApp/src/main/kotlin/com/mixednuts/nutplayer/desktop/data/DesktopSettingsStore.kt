package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.network.ServerUrlInput
import com.mixednuts.nutplayer.domain.network.ServerUrlProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * デスクトップ版の設定（docs/adr/0041）。
 *
 * いま持っているのは接続先だけ。Android の `SettingsDataStore` に相当するが、
 * **保存先が違うので実装は共有しない**（→ [ADR-0038](../../../../../../../docs/adr/0038-share-the-network-layer.md) 決定2）。
 *
 * 接続先は**焼き込まない**（[ADR-0022](../../../../../../../docs/adr/0022-do-not-bake-in-the-server-url.md)）。
 * 未設定のときは空文字を返し、宛先を決めるのは呼び出し側の責任にする。
 */
class DesktopSettingsStore(
    private val json: Json = Json { ignoreUnknownKeys = true },
) : ServerUrlProvider, EditableSettings {

    private val _settings = MutableStateFlow(load())

    val settings: StateFlow<Stored> = _settings.asStateFlow()

    override suspend fun readServerBaseUrl(): String = _settings.value.serverBaseUrl

    override val serverBaseUrl: String get() = _settings.value.serverBaseUrl

    /** 音声キャッシュの上限（docs/adr/0045）。 */
    override val audioCacheLimitBytes: Long get() = _settings.value.audioCacheLimitBytes

    /** 前回の音量（docs/adr/0048）。**起動のたびに全開に戻さない。** */
    val playbackVolume: PlaybackVolume get() = PlaybackVolume.of(_settings.value.playbackVolume)

    /**
     * 音量を覚える。**つまみを離したときだけ呼ぶ。**
     * 動かしている最中に呼ぶと、1回の操作でファイルを何十回も書くことになる。
     */
    fun setPlaybackVolume(volume: PlaybackVolume) {
        update(_settings.value.copy(playbackVolume = volume.value))
    }

    /**
     * 前回選んだ出力（docs/adr/0049）。
     *
     * **機器が見つからなければ既定へ落ちる**（引き当ては C 側が識別子で行う）。
     * 未知の方式名も既定へ落とす。設定ファイルを手で書き換えても壊れないように。
     */
    val outputSettings: OutputSettings
        get() = OutputSettings(
            deviceId = _settings.value.outputDeviceId,
            mode = AudioOutputMode.entries.firstOrNull { it.name == _settings.value.outputMode }
                ?: AudioOutputMode.Shared,
        )

    fun setOutputSettings(settings: OutputSettings) {
        update(
            _settings.value.copy(
                outputDeviceId = settings.deviceId,
                outputMode = settings.mode.name,
            ),
        )
    }

    /** 前回の効果設定（docs/adr/0051）。壊れていても既定へ落ちる。 */
    val effects: EffectSettings
        get() = runCatching { _settings.value.effects.toDomain() }.getOrDefault(EffectSettings.Default)

    /**
     * 効果を覚える。**つまみを離したときに呼ぶ。**
     * 動かしている最中に書くと、1回の操作でファイルを何十回も書くことになる。
     */
    fun setEffects(settings: EffectSettings) {
        update(_settings.value.copy(effects = StoredEffects.of(settings)))
    }

    /**
     * キューの面（docs/adr/0062 決定2）。**既定は閉じている。**
     *
     * 高さは `dp` の数として持つ。**読むときに挟み込む**ので、
     * 設定ファイルを手で書き換えても面が消えたり画面を埋めたりしない。
     */
    val queuePane: QueuePaneSettings
        get() = QueuePaneSettings(
            isOpen = _settings.value.queuePaneOpen,
            heightDp = _settings.value.queuePaneHeight
                .coerceIn(QueuePaneSettings.MINIMUM_HEIGHT_DP, QueuePaneSettings.MAXIMUM_HEIGHT_DP),
        )

    /**
     * 前回の窓の大きさ（docs/adr/0065 決定2）。
     *
     * **画面へ収まるかはここでは見ない。** 画面の広さを知っているのは窓を作る側
     * （`Main`）なので、そちらで [WindowSizeSettings.fittedInto] を通す。
     */
    val windowSize: WindowSizeSettings
        get() = WindowSizeSettings(
            widthDp = _settings.value.windowWidth,
            heightDp = _settings.value.windowHeight,
        )

    /** **閉じるときに1回だけ呼ぶ**（docs/adr/0065 決定4）。掴んでいる間は書かない。 */
    fun setWindowSize(size: WindowSizeSettings) {
        update(_settings.value.copy(windowWidth = size.widthDp, windowHeight = size.heightDp))
    }

    /** 開閉を切り替えたときと、仕切りから指を離したときに呼ぶ。 */
    fun setQueuePane(settings: QueuePaneSettings) {
        update(
            _settings.value.copy(
                queuePaneOpen = settings.isOpen,
                queuePaneHeight = settings.heightDp,
            ),
        )
    }

    override fun setServerBaseUrl(url: String) {
        // 末尾のスラッシュはここでも落とす。ログイン画面は整える前の値を渡してくる。
        update(_settings.value.copy(serverBaseUrl = ServerUrlInput(url).normalized))
    }

    override fun setAudioCacheLimitBytes(bytes: Long) {
        update(_settings.value.copy(audioCacheLimitBytes = bytes.coerceAtLeast(MINIMUM_CACHE_LIMIT_BYTES)))
    }

    /**
     * 前回選んだ出所（docs/adr/0070 決定1・5）。
     *
     * **まだ選んでいなければ null。** 既定でオンラインにしない。
     * 選ばせる前に接続を試みると、オフラインで使いたい人に
     * ログイン画面を見せることになる。
     *
     * 保存された値が壊れていても**選び直しに落ちるだけ。**
     */
    override val librarySource: LibrarySource?
        get() = when (_settings.value.librarySource) {
            SOURCE_ONLINE -> LibrarySource.Online
            SOURCE_OFFLINE -> LibrarySource.Offline(_settings.value.offlineRoot)
            else -> null
        }

    override fun setLibrarySource(source: LibrarySource) {
        update(
            when (source) {
                LibrarySource.Online -> _settings.value.copy(librarySource = SOURCE_ONLINE)
                is LibrarySource.Offline -> _settings.value.copy(
                    librarySource = SOURCE_OFFLINE,
                    offlineRoot = source.root,
                )
            },
        )
    }

    /** オフラインの音源ルート。**出所を変えずに置き場だけ変えるときに使う。** */
    override val offlineRoot: String get() = _settings.value.offlineRoot

    /** 記録をどこまで出すか（docs/adr/0082 決定5）。**既定は標準。** */
    override val logDetail: LogDetail
        get() = if (_settings.value.diagnosticLog) LogDetail.Diagnostic else LogDetail.Standard

    /**
     * 記録の組を変える。
     *
     * **保存するだけ。** [Log] へ反映するのは呼び出し側
     * （接続先や出所の変更と同じ形。docs/adr/0056 決定2）。
     */
    override fun setLogDetail(detail: LogDetail) {
        update(_settings.value.copy(diagnosticLog = detail == LogDetail.Diagnostic))
    }

    private fun update(stored: Stored) {
        _settings.value = stored
        DesktopStorage.write(FILE_NAME, json.encodeToString(Stored.serializer(), stored))
    }

    private fun load(): Stored =
        DesktopStorage.read(FILE_NAME)
            ?.let { runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull() }
            ?: Stored()

    @Serializable
    data class Stored(
        /**
         * ライブラリの出所（docs/adr/0070 決定1・4）。
         *
         * **`LibrarySource` の名前をそのまま持たない。** 型を直列化すると、
         * 名前を変えた瞬間に保存値が読めなくなる（`StoredEffects` と同じ考え方）。
         * 未知の値は「まだ選んでいない」に落とす。
         */
        val librarySource: String = SOURCE_UNSET,

        /**
         * オフラインの音源ルート（docs/adr/0070 決定4）。
         *
         * **既定値を焼き込まない。** 適当な場所を既定にすると
         * 「鳴らない理由が分からない」状態を作る（接続先 URL と同じ。docs/adr/0022）。
         */
        val offlineRoot: String = "",

        /** 未設定は空文字。**既定値を焼き込まない。** */
        val serverBaseUrl: String = "",
        val audioCacheLimitBytes: Long = DEFAULT_AUDIO_CACHE_LIMIT_BYTES,
        /** 0.0〜1.0。既定は原音そのまま。 */
        val playbackVolume: Float = 1f,
        /** 空なら Windows の既定に追随する。 */
        val outputDeviceId: String = "",
        /** `AudioOutputMode` の名前。未知の値は既定へ落とす。 */
        val outputMode: String = "",
        val effects: StoredEffects = StoredEffects(),
        /** キューの面を開いているか（docs/adr/0062 決定2）。 */
        val queuePaneOpen: Boolean = false,
        /** キューの面の高さ（dp）。読むときに挟み込む。 */
        val queuePaneHeight: Float = QueuePaneSettings.DEFAULT_HEIGHT_DP,
        /** 前回の窓の大きさ（dp。docs/adr/0065 決定2）。位置は持たない。 */
        val windowWidth: Float = WindowSizeSettings.DEFAULT_WIDTH_DP,
        val windowHeight: Float = WindowSizeSettings.DEFAULT_HEIGHT_DP,
        /**
         * 記録を調査用まで出すか（docs/adr/0082 決定5）。
         *
         * **既定は false ＝ 標準。** 常時 `DEBUG` を書き続けない。
         * `LogDetail` の名前をそのまま持たないのは `librarySource` と同じ理由
         * （型を直列化すると、名前を変えた瞬間に保存値が読めなくなる）。
         */
        val diagnosticLog: Boolean = false,
    )

    companion object {

        /**
         * 音声キャッシュの上限の既定値。**Android の 2GB とは別に決める。**
         *
         * `AppSettings.DEFAULT_AUDIO_CACHE_LIMIT_BYTES` が 2GB なのは端末の空きを
         * 気にしてのこと。ハイレゾ1曲が 80MB あるので、2GB では 25 曲しか置けない。
         * PC の空きはそこまで切迫しないので 8GB（約 100 曲）にする。
         */
        const val DEFAULT_AUDIO_CACHE_LIMIT_BYTES: Long = 8L * 1024 * 1024 * 1024

        /** これ未満にすると1曲も置けない。80MB の曲を数曲は抱えられる値。 */
        const val MINIMUM_CACHE_LIMIT_BYTES: Long = 512L * 1024 * 1024

        private const val FILE_NAME = "settings.json"

        /**
         * 出所の保存値（docs/adr/0070 決定1）。
         *
         * **まだ選んでいない**状態を空文字で表す。既定でどちらかに寄せない。
         */
        private const val SOURCE_UNSET = ""
        private const val SOURCE_ONLINE = "online"
        private const val SOURCE_OFFLINE = "offline"
    }
}
