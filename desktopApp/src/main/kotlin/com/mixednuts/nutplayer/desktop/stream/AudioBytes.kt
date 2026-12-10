package com.mixednuts.nutplayer.desktop.stream

import java.lang.foreign.MemorySegment

/**
 * miniaudio の VFS へ渡す読み出し口（docs/adr/0043、docs/adr/0069 決定4）。
 *
 * 実装は2つある。**どちらも暗号化されたキャッシュの上に乗る。**
 *
 * | 実装 | 何を読むか |
 * |---|---|
 * | [RemoteAudioBytes] | 落としながら読む（`<trackId>.part`） |
 * | [CachedAudioBytes] | 揃ったものを読む（`<trackId>`） |
 *
 * 暗号化する前は、揃ったものを `MiniAudioFileSource` で**直接開いていた**。
 * miniaudio は暗号文を読めないので、揃った側もこの口を通す（docs/adr/0069 決定4）。
 *
 * ## 名前を変えないこと
 *
 * [MiniAudioStreamSource][com.mixednuts.nutplayer.desktop.audio.MiniAudioStreamSource] が
 * **`findVirtual` で [read] と [seek] を名前引きしている。**
 * 改名すると `NoSuchMethodException` になるが、**コンパイルも起動も通り、
 * 曲を鳴らした瞬間に初めて落ちる**（docs/adr/0060 決定2）。
 * 難読化する配布物では `proguard-rules.pro` の keep が要る。
 */
interface AudioBytes : AutoCloseable {

    /** 音源全体の大きさ。分からないうちは 0。 */
    val totalBytes: Long

    /**
     * [buffer] へ [bytesToRead] バイト読む。読めた数を返す。0 は終端、負は異常。
     *
     * **C から呼び戻される。例外を投げ返さない。**
     *
     * ## 要求より少なく返してよいのは、本当の終端だけ
     *
     * **miniaudio の VFS は「要求より少ない＝終端」と解釈する**
     * （`native/nutaudio.c` の `nut_stream_on_read`）。
     *
     * ```c
     * *pBytesRead = (size_t)read;
     * return (read == 0) ? MA_AT_END : MA_SUCCESS;
     * ```
     *
     * **まだ手元に無いだけ、という理由で短く返してはいけない。**
     * デコーダが曲の終わりと判断して次の曲へ飛ぶ。
     * しかも読み出し側は失敗していないので、**どこにも異常が出ない。**
     *
     * 2026-12-11 に [RemoteAudioBytes] で実際に踏んだ。
     * 落とし手が追いつくまで待つこと。待ち切れないなら負を返す（異常として扱われる）。
     */
    fun read(buffer: MemorySegment, bytesToRead: Int): Int

    /** 先頭からの絶対位置へ移る。成功なら 1。**C から呼び戻される。** */
    fun seek(absoluteOffset: Long): Int
}
