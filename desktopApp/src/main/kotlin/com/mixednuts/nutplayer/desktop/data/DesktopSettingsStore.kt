package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.desktop.audio.OutputSettings
import com.mixednuts.nutplayer.domain.audio.AudioOutputMode
import com.mixednuts.nutplayer.domain.audio.EffectSettings
import com.mixednuts.nutplayer.domain.audio.PlaybackVolume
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

    override fun setServerBaseUrl(url: String) {
        // 末尾のスラッシュはここでも落とす。ログイン画面は整える前の値を渡してくる。
        update(_settings.value.copy(serverBaseUrl = ServerUrlInput(url).normalized))
    }

    override fun setAudioCacheLimitBytes(bytes: Long) {
        update(_settings.value.copy(audioCacheLimitBytes = bytes.coerceAtLeast(MINIMUM_CACHE_LIMIT_BYTES)))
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
    }
}
