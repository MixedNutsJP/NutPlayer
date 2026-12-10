package com.mixednuts.nutplayer.desktop.stream

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.InputStream
import java.lang.foreign.MemorySegment
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * サーバ上の音源を**バイト列として**見せる（docs/adr/0043）。
 *
 * ```
 * 別スレッド  HTTP Range ──▶ <trackId>.part へ位置指定で書く ──▶ ByteRanges に記録
 * デコード側  read()/seek() ──▶ 手元にあれば即返す。無ければ待つか、落とす先を変えさせる
 * ```
 *
 * **1曲落とし切ってから鳴らすのをやめるためのもの。**
 * 落とすのは 3.2MB/s、鳴らすのに要るのは 48kHz/24bit で 0.5MB/s 前後なので、
 * 先頭が数百 KB 届いた時点で鳴らし始めれば以降は追い越されない。
 *
 * ## シークしたとき
 *
 * まだ落ちていない位置を読まれたら、**落とす先をそこへ移す**（[redirect]）。
 * 飛ばした部分は穴として残るが、末尾まで落とし終えたあと [ByteRanges.firstGap] が
 * 指す穴を埋めに戻るので、聴き続けていればいずれ揃う。
 *
 * ## 待つことについて
 *
 * [read] は手元に無ければ待つ。呼ぶのは**デコードスレッド**であり、
 * リアルタイムスレッドではない（docs/adr/0034 決定1）。
 * ただし [DesktopPlayer][com.mixednuts.nutplayer.desktop.audio.DesktopPlayer] の
 * 再生ループはこの間止まるので、[MAX_WAIT_MS] で頭打ちにしてある。
 */
class RemoteAudioBytes private constructor(
    private val client: OkHttpClient,
    private val url: String,
    private val cache: PartialFileCache,
) : AudioBytes {

    private val total = AtomicLong(UNKNOWN)

    /** デコーダが次に読む位置。C 側の cursor と対になる。 */
    private val cursor = AtomicLong(0L)

    /** 落とし手が次に書く位置。**近ければ待つ、遠ければ移す**の判断に使う。 */
    private val frontier = AtomicLong(0L)

    /** 落とす先を移してほしい位置。[NO_REDIRECT] なら要求なし。 */
    private val redirect = AtomicLong(NO_REDIRECT)

    private val closed = AtomicBoolean(false)

    /** 大きさが分かるまで [open] を待たせる。 */
    private val sized = CountDownLatch(1)

    private val downloader = Thread({ download() }, "nutplayer-stream").apply { isDaemon = true }

    /** 音源全体の大きさ。分からないうちは 0。 */
    override val totalBytes: Long get() = total.get().coerceAtLeast(0L)

    // ---- デコーダ側から呼ばれる（C の nut_read_proc / nut_seek_proc） ----

    /**
     * [buffer] へ最大 [bytesToRead] バイト読む。読めた数を返す。0 は終端、負は異常。
     *
     * **C から呼び戻される。例外を投げ返さない。**
     */
    override fun read(buffer: MemorySegment, bytesToRead: Int): Int =
        runCatching { readInto(buffer, bytesToRead) }.getOrDefault(FAILED)

    /** 先頭からの絶対位置へ移る。成功なら 1。**C から呼び戻される。** */
    override fun seek(absoluteOffset: Long): Int {
        if (closed.get() || absoluteOffset < 0L) return 0
        cursor.set(absoluteOffset)
        return 1
    }

    private fun readInto(buffer: MemorySegment, bytesToRead: Int): Int {
        if (closed.get()) return FAILED
        if (bytesToRead <= 0) return 0

        val size = total.get()
        val position = cursor.get()
        if (size > 0L && position >= size) return 0

        val wanted = if (size > 0L) minOf(bytesToRead.toLong(), size - position).toInt() else bytesToRead
        val ready = awaitAvailable(position, wanted)
        if (ready <= 0) return FAILED

        // 長さ 0 で渡ってくるので、書ける長さを与え直してから ByteBuffer として扱う。
        val target = buffer.reinterpret(ready.toLong()).asByteBuffer()
        val read = cache.read(position, target)
        if (read <= 0) return FAILED

        cursor.set(position + read)
        return read
    }

    /**
     * [position] から [wanted] バイト**すべて**揃うまで待つ。待ち切れなければ 0。
     *
     * ## 足りないぶんを返してはいけない
     *
     * **miniaudio の VFS は「要求より少ない＝終端」と解釈する**
     * （`native/nutaudio.c` の `nut_stream_on_read`）。
     *
     * ```c
     * *pBytesRead = (size_t)read;
     * return (read == 0) ? MA_AT_END : MA_SUCCESS;
     * ```
     *
     * 短く返すと、**落とし手が一瞬追いつかなかっただけで
     * デコーダが曲の終わりと判断し、次の曲へ飛ぶ。**
     * 読み出し側は失敗していないので、どこにも異常が出ない。
     *
     * 2026-12-11 に実際に踏んだ。ADR-0069 でキャッシュを捨てた結果、
     * 全曲が落としながらの再生になって露見した
     * （それまでは揃った曲をファイルとして直接開いていた）。
     *
     * [wanted] は呼び出し側で**残り長さに丸めてある**ので、
     * 本当の終端では「残り全部」を待つことになり、止まらない。
     */
    private tailrec fun awaitAvailable(position: Long, wanted: Int, waitedMs: Long = 0L): Int {
        if (closed.get()) return 0

        if (cache.availableFrom(position) >= wanted) return wanted

        if (waitedMs >= MAX_WAIT_MS) return 0
        if (needsRedirect(position)) redirect.set(position)

        Thread.sleep(POLL_MS)
        return awaitAvailable(position, wanted, waitedMs + POLL_MS)
    }

    /**
     * 落とす先を移してもらうべきか。
     *
     * **落とし手のすぐ先なら待つ。** じきに届くのに落とし直させると、
     * 目の前まで来ていたぶんを穴にしてしまう。
     */
    private fun needsRedirect(position: Long): Boolean {
        if (redirect.get() != NO_REDIRECT) return false
        val head = frontier.get()
        return position < head || position > head + NEAR_BYTES
    }

    // ---- 落とす側 ----

    private fun download() {
        try {
            drive(0L)
        } catch (_: InterruptedException) {
            // close() から起こされた。畳むだけ。
        } finally {
            sized.countDown()
        }
    }

    /**
     * [start] から落とし、行き先が変わったら追随する。
     *
     * **状態を引数で持ち回る**（docs/06-coding-standards.md §1.2）。
     */
    private tailrec fun drive(start: Long) {
        if (closed.get()) return

        val size = total.get()
        if (size > 0L && cache.isComplete(size)) return // 揃った。もう出番は無い

        if (start < 0L) {
            // 行き先が無い。要求が来るまで休む。
            Thread.sleep(IDLE_WAIT_MS)
            return drive(redirect.getAndSet(NO_REDIRECT))
        }

        frontier.set(start)
        val reached = runCatching { fetchFrom(start) }.getOrDefault(start)
        if (closed.get()) return

        val asked = redirect.getAndSet(NO_REDIRECT)
        val next = if (asked != NO_REDIRECT) asked else cache.firstGap(total.get())

        if (next == start && reached == start) {
            // 1バイトも進めず、行き先も変わらない。同じ要求で叩き続けない。
            Thread.sleep(IDLE_WAIT_MS)
            return drive(redirect.getAndSet(NO_REDIRECT))
        }
        return drive(next)
    }

    /** [start] から落とせるだけ落とす。返すのは到達した位置。 */
    private fun fetchFrom(start: Long): Long {
        val request = Request.Builder().url(url).header("Range", "bytes=$start-").build()

        return client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return start

            /*
             * **206 が返らなければサーバは Range を無視している。**
             * その場合ボディは先頭からなので、書き込む位置も先頭に戻す。
             * 途中から書いたことにすると、丸ごと別の音が混ざる。
             */
            val offset = if (response.code == PARTIAL_CONTENT) start else 0L
            publishSize(response, offset)

            body.byteStream().use { input -> copyInto(input, offset) }
        }
    }

    /** 応答の見出しから全体の大きさを拾う。1度きり。 */
    private fun publishSize(response: Response, offset: Long) {
        if (total.get() != UNKNOWN) return

        val size = if (response.code == PARTIAL_CONTENT) {
            // Content-Range: bytes <from>-<to>/<total>
            response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
        } else {
            response.body?.contentLength()?.takeIf { it >= 0L }?.plus(offset)
        }

        if (size != null && size > 0L) {
            total.set(size)
            sized.countDown()
        }
    }

    private tailrec fun copyInto(input: InputStream, offset: Long, buffer: ByteArray = ByteArray(CHUNK_BYTES)): Long {
        if (closed.get() || redirect.get() != NO_REDIRECT) return offset

        val read = input.read(buffer)
        if (read < 0) return offset

        cache.write(offset, buffer, read)
        frontier.set(offset + read)
        return copyInto(input, offset + read, buffer)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        downloader.interrupt()
        downloader.join(JOIN_WAIT_MS)
        cache.close(total.get())
    }

    companion object {

        /**
         * 開く。大きさが分かるまで待つので、**再生スレッドから呼ばない**
         * （docs/adr/0042 決定6）。開けなければ null。
         */
        fun open(
            client: OkHttpClient,
            url: String,
            partialPath: Path,
            completePath: Path,
            cipher: CacheCipher,
        ): RemoteAudioBytes? {
            val bytes = RemoteAudioBytes(client, url, PartialFileCache(partialPath, completePath, cipher))
            bytes.downloader.start()

            val known = bytes.sized.await(SIZE_TIMEOUT_SECONDS, TimeUnit.SECONDS) && bytes.total.get() > 0L
            if (!known) {
                bytes.close()
                return null
            }
            return bytes
        }

        /** 読み出しが失敗したことを C 側へ伝える値。 */
        private const val FAILED = -1

        private const val UNKNOWN = -1L
        private const val NO_REDIRECT = -1L

        private const val PARTIAL_CONTENT = 206

        /** 1回に読み取る量。細かすぎると区間の畳み込みが増える。 */
        private const val CHUNK_BYTES = 64 * 1024

        /**
         * 落とし手の「すぐ先」とみなす幅。3.2MB/s なら約 0.15 秒ぶん。
         * これより近ければ落とし直させず待つ。
         */
        private const val NEAR_BYTES = 512L * 1024

        /**
         * 手元に無いバイトを待つ上限。
         *
         * **再生ループはこの間止まる。** 回線が死んでいるときに固まったままにしないため、
         * ここで切って音源が尽きた扱いにする（次の曲へ進む）。
         */
        private const val MAX_WAIT_MS = 15_000L

        private const val POLL_MS = 5L
        private const val IDLE_WAIT_MS = 20L
        private const val JOIN_WAIT_MS = 500L

        /** 大きさが分かるまで待つ上限。接続確立ぶんを見込む。 */
        private const val SIZE_TIMEOUT_SECONDS = 20L
    }
}
