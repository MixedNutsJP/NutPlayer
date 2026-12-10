package com.mixednuts.nutplayer.domain.tag

import java.io.InputStream

/**
 * タグを読む相手の音源1件（docs/adr/0076 決定2）。
 *
 * **どこにあるかを問わない。** 当初は [java.nio.file.Path] を直に受けていたが、
 * **Android ではスコープドストレージのためパスで開けない**（docs/adr/0076 背景2）。
 * SAF の `content://` から開く道を通すために、ここで1枚挟んだ。
 *
 * | | 実装 |
 * |---|---|
 * | Windows | `PathAudioFileRef`（`Files.newInputStream`） |
 * | Android | `DocumentAudioFileRef`（`contentResolver.openInputStream`） |
 *
 * ## これで足りる理由
 *
 * **タグの読み手は3つとも逐次読み。** 前から読むだけで巻き戻さないので、
 * 必要なのは「開く手」と、MP3 が尺を出すための「大きさ」だけ。
 * ランダムアクセスを求めていたら、この抽象では済まなかった。
 *
 * ## `android.net.Uri` を持ち込まない
 *
 * `shared` は Android を一切 import しない（docs/adr/0037）。
 * Android 側の実装が文字列の参照を受け、**内側で `Uri.parse` する。**
 * `AndroidDocumentGateway` と同じ作り（docs/06 §2.4）。
 */
interface AudioFileRef {

    /**
     * ファイル名。**拡張子の判定に使う。**
     *
     * **相対パスを渡さないこと。** 題材のアルバム名が
     * `μ's Complete BEST BOX Chapter.07` のように**点を含む**ため、
     * パス全体から拡張子を取ると `07/…` を掴む（docs/adr/0076 の検証）。
     */
    val fileName: String

    /**
     * ファイルの大きさ。**MP3 の尺の計算に要る。**
     *
     * MP3 は（VBR ヘッダが無いとき）音声部分の総バイト数とビットレートから
     * 尺を割り出す。分からなければ 0 を返してよく、その場合は尺が null になる。
     */
    val sizeBytes: Long

    /**
     * 読み出しを始める。**呼ぶ側が閉じる。**
     *
     * 毎回先頭から読めること。読み手は1度の `read` で1回だけ開く。
     */
    fun openStream(): InputStream
}
