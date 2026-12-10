package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.model.Track

/**
 * 1ファイルぶんの索引（docs/adr/0070 決定9）。
 *
 * **タグを読み直すかどうかは、この3つの一致で決める。**
 *
 * | 見るもの | なぜ |
 * |---|---|
 * | [relativePath] | 引き当ての鍵。ルートが変われば全部変わる |
 * | [sizeBytes] | 書き換えればまず変わる |
 * | [lastModifiedMillis] | 同上。**大きさだけでは足りない**（同じ長さの書き換えがある） |
 *
 * 中身のハッシュは使わない。**全ファイルを読むことになり、
 * タグを読み直すのと変わらなくなる**（docs/adr/0070 の却下案）。
 */
data class ScannedTrack(
    val relativePath: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val track: Track,
) {
    /** 同じファイルとみなせるか。**3つとも一致したときだけ。** */
    fun matches(sizeBytes: Long, lastModifiedMillis: Long): Boolean =
        this.sizeBytes == sizeBytes && this.lastModifiedMillis == lastModifiedMillis
}

/**
 * 索引の置き場（docs/adr/0070 決定9）。
 *
 * **保持の仕方はプラットフォームの都合**なので契約だけを置く
 * （`SessionStore` や `DocumentGateway` と同じ形。docs/adr/0037）。
 * Windows は JSON、Android は Room になる見込み。
 *
 * ## 無くても壊れないこと
 *
 * **読めなければ空を返す。投げない。** 索引はただの早道で、
 * 失っても全件読み直せば同じ結果になる。
 * プレイリストと違い、**捨てて困るものではない**（docs/adr/0055 とは逆の扱い）。
 */
interface ScanIndexStore {

    /**
     * 前回の索引。**[root] が前回と違えば空を返すこと。**
     *
     * 相対パスはルートからの相対なので、ルートが変われば
     * **同じ相対パスが別の曲を指す。** 使い回すと別の曲のタグが付く。
     */
    fun read(root: String): List<ScannedTrack>

    /** 書く。**失敗しても投げない**（次回また読み直すだけ）。 */
    fun write(root: String, tracks: List<ScannedTrack>)
}

/** 何も覚えない索引。試験と、索引を持たない経路で使う。 */
object NoScanIndex : ScanIndexStore {

    override fun read(root: String): List<ScannedTrack> = emptyList()

    override fun write(root: String, tracks: List<ScannedTrack>) = Unit
}
