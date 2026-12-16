package com.mixednuts.nutplayer.desktop.stream

import com.mixednuts.nutplayer.desktop.log.Log
import com.mixednuts.nutplayer.domain.model.TrackId
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createDirectories
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.name

/**
 * 落とした音源の置き場と、その大きさの上限（docs/adr/0045）。
 *
 * ```
 * <cache>/<trackId>        揃ったもの。次からは直接開く
 * <cache>/<trackId>.part   落としかけ
 * ```
 *
 * **上限を超えたら古いものから捨てる。** 基準は最終更新時刻で、
 * キャッシュから開いたときに [touch] で押し直すので、実質**最後に聴いた順**になる。
 *
 * Windows の最終アクセス時刻は既定で更新されない（`NtfsDisableLastAccessUpdate`）ので、
 * そちらには頼らない。
 *
 * ## 使っているファイルを消さないこと
 *
 * **OS に任せない。** 「開いているファイルは消せない」は Windows でも成り立たない。
 * Java の `FileChannel` は `FILE_SHARE_DELETE` を付けて開くので、
 * **落としかけのファイルは開いたまま消せてしまう**（2026-08-12 にテストで判明）。
 * 消えた後も書き込みは続き、名前が無いので昇格だけが黙って失敗する。
 *
 * そこで [claim] / [release] で**使っているものを明示的に押さえる。**
 * 押さえている間は [trim] の対象から外す。
 *
 * 捨てる前に [touch] を呼ぶことで、**これから開くものが最も新しくなる**ようにもしてある。
 */
class AudioCache(
    val directory: Path,
    /**
     * 上限。**呼ぶたびに読み直す。**
     *
     * 設定を変えたその場で効かせるため（[ADR-0046](../../../../../../../docs/adr/0046-edit-the-cache-limit-from-a-desktop-settings-pane.md)）。
     * Android 版は Media3 の `SimpleCache` が生成時にしか上限を受け取らないので
     * 次回起動からになるが、こちらにその制約は無い。
     */
    private val limit: () -> Long,
) {
    /** いま効いている上限。 */
    val limitBytes: Long get() = limit()

    init {
        directory.createDirectories()
    }

    /**
     * いま使っている曲。**捨ててはいけないもの。**
     *
     * 同じ曲を二重に開くことはいまの経路では起きないが、
     * 起きたときに片方の [release] で無防備にならないよう数で持つ。
     */
    private val claimed = AtomicReference<Map<String, Int>>(emptyMap())

    /** 使い始める。返すのは [release] に渡す名前。 */
    fun claim(id: TrackId): String {
        val name = nameOf(id)
        claimed.updateAndGet { it + (name to (it[name] ?: 0) + 1) }
        return name
    }

    /** 使い終わった。 */
    fun release(name: String) {
        claimed.updateAndGet {
            val remaining = (it[name] ?: 0) - 1
            if (remaining <= 0) it - name else it + (name to remaining)
        }
    }

    /** 揃ったものの置き場。**拡張子を付けない**（miniaudio は中身を見て判定する）。 */
    fun completeFileOf(id: TrackId): Path = directory.resolve(nameOf(id))

    /** 落としかけの置き場。 */
    fun partialFileOf(id: TrackId): Path = Path.of("${completeFileOf(id)}$PARTIAL_SUFFIX")

    /**
     * **その1曲だけを捨てる**（docs/adr/0073 決定2）。
     *
     * 中身が壊れていたときに落とし直すために使う。
     * 落としかけ（`.part`）も一緒に捨てる。**半端なものを残さない。**
     *
     * **開いたままでは消せない**（Windows）。呼ぶ側が先に閉じること。
     * 消せたかを返すので、消せなければ落とし直しても同じものを読む。
     */
    fun discard(id: TrackId): Boolean {
        val complete = completeFileOf(id)
        val partial = partialFileOf(id)
        val removed = runCatching { Files.deleteIfExists(complete) }.getOrDefault(false)
        runCatching { Files.deleteIfExists(partial) }
        return removed
    }

    /** 使った印を押す。捨てる順を決める基準。 */
    fun touch(path: Path) {
        runCatching { Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis())) }
    }

    /** いま占めている大きさ。落としかけも数える。 */
    fun sizeBytes(): Long = entries().sumOf { it.sizeBytes }

    /**
     * 上限を超えていれば古いものから捨てる。
     *
     * **新しく落とし始める前に呼ぶ。** 上限を超えてから捨てるので、
     * 一時的に1曲ぶん（80MB 前後）は超える。
     */
    fun trim(): Result {
        // 上限は1回だけ読む。回している途中で変わると、どこで止まるかが読めなくなる。
        val limitBytes = limit()

        val all = entries().sortedBy { it.lastModifiedMillis }
        val total = all.sumOf { it.sizeBytes }
        if (total <= limitBytes) return Result(deletedCount = 0, freedBytes = 0L, sizeBytes = total)

        // 使っているものは候補から外す。**大きさは総量に残したまま**にする（消せないので）。
        val candidates = all.filterNot { isClaimed(it.path.name) }
        val result = deleteOldest(candidates, limitBytes, total, deleted = 0, freed = 0L)
        if (result.deletedCount > 0) {
            Log.info(
                "CACHE [捨てた=${result.deletedCount} 件 / ${result.freedBytes / MIB} MB," +
                    " 残り=${result.sizeBytes / MIB} MB, 上限=${limitBytes / MIB} MB]",
            )
        }
        return result
    }

    /**
     * 全部捨てる（docs/adr/0056 決定3）。
     *
     * **接続先が変わったときだけ呼ぶ。** ファイル名は曲 id そのものなので、
     * 別のサーバに同じ id の曲があると**前のサーバの音がそのまま鳴る。**
     * 落とし直しは高くつくが、違う曲が鳴るよりはよい。
     *
     * 押さえている曲（[claim] 中）は [trim] と同じく残す。呼ぶのは再生を止めた後なので、
     * 実際には残らない想定。
     */
    fun clear(): Result {
        val all = entries()
        return deleteOldest(
            remaining = all.filterNot { isClaimed(it.path.name) },
            // 「上限0まで整理する」＝全部消す。捨て方を2通り持たない。
            limitBytes = 0,
            total = all.sumOf { it.sizeBytes },
            deleted = 0,
            freed = 0L,
        )
    }

    /**
     * 上限を下回るまで先頭（＝最も古い）から消す。
     *
     * **状態を引数で持ち回る**（docs/06-coding-standards.md §1.2）。
     * 消せなかったもの（別プロセスが掴んでいる等）は大きさを残したまま次へ進む。
     */
    private tailrec fun deleteOldest(
        remaining: List<Entry>,
        limitBytes: Long,
        total: Long,
        deleted: Int,
        freed: Long,
    ): Result {
        if (total <= limitBytes || remaining.isEmpty()) {
            return Result(deletedCount = deleted, freedBytes = freed, sizeBytes = total)
        }

        val oldest = remaining.first()
        val removed = runCatching { Files.deleteIfExists(oldest.path) }.getOrDefault(false)

        return deleteOldest(
            remaining = remaining.drop(1),
            limitBytes = limitBytes,
            total = if (removed) total - oldest.sizeBytes else total,
            deleted = if (removed) deleted + 1 else deleted,
            freed = if (removed) freed + oldest.sizeBytes else freed,
        )
    }

    private fun entries(): List<Entry> =
        runCatching {
            Files.list(directory).use { stream ->
                stream.toList().mapNotNull { path ->
                    runCatching {
                        Entry(
                            path = path,
                            sizeBytes = path.fileSize(),
                            lastModifiedMillis = path.getLastModifiedTime().toMillis(),
                        )
                    }.getOrNull()
                }
            }
        }.getOrDefault(emptyList())

    /** 揃っているものの数と、落としかけの数。 */
    fun countByState(): Counts {
        val names = entries().map { it.path.name }
        return Counts(
            complete = names.count { !it.endsWith(PARTIAL_SUFFIX) },
            partial = names.count { it.endsWith(PARTIAL_SUFFIX) },
        )
    }

    /** 落としかけと揃ったもののどちらでも、押さえている曲なら true。 */
    private fun isClaimed(fileName: String): Boolean =
        claimed.get().containsKey(fileName.removeSuffix(PARTIAL_SUFFIX))

    private fun nameOf(id: TrackId): String = "${id.value}"

    data class Result(val deletedCount: Int, val freedBytes: Long, val sizeBytes: Long)

    data class Counts(val complete: Int, val partial: Int)

    private data class Entry(val path: Path, val sizeBytes: Long, val lastModifiedMillis: Long)

    companion object {

        /** 落としかけに付ける印。揃うまで本ファイルにしない。 */
        const val PARTIAL_SUFFIX = ".part"

        private const val MIB = 1024L * 1024
    }
}
