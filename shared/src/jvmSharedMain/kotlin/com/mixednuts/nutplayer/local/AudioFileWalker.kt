package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.tag.AudioFileRef

/**
 * 歩いて見つけた音源1件（docs/adr/0076 決定3）。
 *
 * **[relativePath] から拡張子を取らないこと。** 題材のアルバム名が
 * `μ's Complete BEST BOX Chapter.07` のように点を含むため、
 * パス全体から取ると `07/…` を掴む。拡張子は [AudioFileRef.fileName] から取る。
 */
data class WalkedFile(
    /**
     * 選んだ根からの相対パス。**区切りは `/` に揃えてある。**
     *
     * `LocalIds.trackId` の素になるので、**OS で変わってはいけない**
     * （docs/adr/0070 決定3・docs/adr/0076 決定4）。
     * Windows と Android で同じ値が出ることが、M3U の相互読みの前提。
     */
    val relativePath: String,
    val sizeBytes: Long,
    /** 更新時刻。**索引と突き合わせて「読み直すか」を決める**（docs/adr/0070 決定9）。 */
    val lastModifiedMillis: Long,
    val ref: AudioFileRef,
)

/**
 * 音源の置き場を歩く（docs/adr/0076 決定3）。
 *
 * **platform ごとに1つ。** 歩き方だけがプラットフォームに依り、
 * 索引の照合と [com.mixednuts.nutplayer.domain.model.Track] の組み立ては
 * [LocalLibraryScanner] が共有で持つ。あれが本体で、歩き方は入口にすぎない。
 *
 * | | 歩き方 |
 * |---|---|
 * | Windows | `Files.walkFileTree`（属性が無料で付いてくる。docs/adr/0070 決定9） |
 * | Android | `DocumentsContract`（SAF。パスでは歩けない。docs/adr/0076 背景2） |
 *
 * ## 投げないこと
 *
 * **読めないフォルダは飛ばす。** 権限の無いフォルダが1つあるだけで
 * ライブラリ全体が出ない、という状態を作らない。
 */
interface AudioFileWalker {

    /**
     * 音源を1件ずつ返す。**順序は決めない**（並べるのは `InMemoryLibrary` の仕事）。
     *
     * 遅延列にしてよい。走査は曲数ぶんのタグ読みを伴うので、
     * **全部集めてから返すと最初の1件までが遠くなる。**
     */
    fun walk(): Sequence<WalkedFile>
}
