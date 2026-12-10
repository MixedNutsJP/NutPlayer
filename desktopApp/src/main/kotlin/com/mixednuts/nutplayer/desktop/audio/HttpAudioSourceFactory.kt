package com.mixednuts.nutplayer.desktop.audio

import com.mixednuts.nutplayer.desktop.stream.AudioCache
import com.mixednuts.nutplayer.desktop.stream.CacheCipher
import com.mixednuts.nutplayer.desktop.stream.CachedAudioBytes
import com.mixednuts.nutplayer.desktop.stream.PartialFileCache
import com.mixednuts.nutplayer.desktop.stream.RemoteAudioBytes
import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.network.ServerUrlProvider
import com.mixednuts.nutplayer.remote.StreamUrls
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import kotlin.io.path.exists
import kotlin.io.path.fileSize

/**
 * サーバから音源を取る（docs/adr/0042・[ADR-0043](../../../../../../../docs/adr/0043-feed-the-decoder-with-http-range.md)）。
 *
 * ```
 * 揃っている   ── ファイルとして開く（実測 41ms）
 * それ以外     ── HTTP Range で食わせながら鳴らす（実測 328ms）
 * ```
 *
 * **1曲落とし切ってから鳴らす形はやめた。** 48kHz/24bit の1曲は約 80MB あり、
 * 2026-08-12 の実測で**鳴り出すまで 25 秒**かかっていた。
 *
 * 落とす速さ（約 3.2MB/s）は鳴らすのに要る速さ（約 0.5MB/s）を大きく上回るので、
 * 先頭が届いた時点で鳴らし始めれば以降は追い越されない。
 */
class HttpAudioSourceFactory(
    private val client: OkHttpClient,
    private val serverUrls: ServerUrlProvider,
    private val cache: AudioCache,
    /** 置き場の暗号（docs/adr/0069 決定2）。落とすときも読むときも同じものを通す。 */
    private val cipher: CacheCipher,
    /**
     * 取りに行く音質。
     *
     * デスクトップは回線を選べないので**常に原音**にする。Android は接続種別で
     * 出し分ける（[ADR-0025](../../../../../../../docs/adr/0025-choose-stream-quality-by-network.md)）が、
     * あれは「モバイル回線の通信量」という携帯固有の事情。
     */
    private val quality: StreamQuality = StreamQuality.ORIGIN,
) : AudioSourceFactory {

    /**
     * 開く。**呼ぶのは読み込み用スレッド**（docs/adr/0042 決定6）。
     *
     * 置き場の整理もここで行う（[ADR-0045](../../../../../../../docs/adr/0045-bound-the-audio-cache-and-switch-the-title-when-the-sound-does.md)）。
     * **これから使うものに印を押してから捨てる**ので、いま開くものは捨てられない。
     */
    override fun open(track: Track): AudioSource? {
        // **先に押さえてから整理する。** いま開くものを捨ててしまわないため。
        val claim = cache.claim(track.id)
        val source = runCatching { openClaimed(track) }.getOrNull()

        if (source == null) {
            cache.release(claim)
            return null
        }
        return ReleasingSource(source) { cache.release(claim) }
    }

    private fun openClaimed(track: Track): AudioSource? {
        val complete = cache.completeFileOf(track.id)

        /*
         * **nonce のぶんより大きいか**を見る（docs/adr/0069 決定3）。
         * 中身が 0 バイトでも先頭16バイトは入っているので、
         * `> 0` のままだと「揃っている」と誤って読みに行く。
         */
        val cached = complete.exists() && complete.fileSize() > PartialFileCache.HEADER_BYTES
        if (cached) cache.touch(complete)

        cache.trim()

        if (cached) {
            // **揃っていても VFS 経由で読む**（docs/adr/0069 決定4）。暗号文は直接開けない。
            val bytes = CachedAudioBytes.open(complete, cipher)
            if (bytes != null) {
                return MiniAudioStreamSource.open(
                    bytes = bytes,
                    hintName = hintNameOf(track),
                    durationSeconds = track.durationSeconds,
                )
            }
            // 開けなかった。落とし直す経路へ落ちる。
        }

        val base = runBlocking { serverUrls.readServerBaseUrl() }
        if (base.isBlank()) return null

        val bytes = RemoteAudioBytes.open(
            client = client,
            url = StreamUrls.stream(base, track.id, quality),
            partialPath = cache.partialFileOf(track.id),
            completePath = complete,
            cipher = cipher,
        ) ?: return null

        return MiniAudioStreamSource.open(
            bytes = bytes,
            hintName = hintNameOf(track),
            durationSeconds = track.durationSeconds,
        )
    }

    /**
     * 閉じたときに置き場の押さえを外す器。
     *
     * **[AudioSourceFactory] は開くところしか見ていない**ので、
     * いつ使い終わったかを知る手立てがここしかない。
     */
    private class ReleasingSource(
        private val delegate: AudioSource,
        private val release: () -> Unit,
    ) : AudioSource by delegate {

        override fun close() {
            delegate.close()
            release()
        }
    }

    /**
     * 形式の当たりを付けるための名前。**拡張子しか使われない。**
     *
     * サーバが返すものが元ファイルと同じ形式とは限らないので、
     * 外れても総当たりで開ける（`nut_decoder_open_stream`）。
     */
    private fun hintNameOf(track: Track): String =
        track.relativePath?.substringAfterLast('/')?.takeIf { it.contains('.') } ?: DEFAULT_HINT

    private companion object {
        const val DEFAULT_HINT = "stream"
    }
}
