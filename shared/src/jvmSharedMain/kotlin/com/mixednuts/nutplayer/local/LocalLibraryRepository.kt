package com.mixednuts.nutplayer.local

import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.repository.InMemoryLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * 手元のフォルダを見る [LibraryRepository]（docs/adr/0070）。
 *
 * **[InMemoryLibrary] をそのまま使い回す。** あれの KDoc にこうある。
 *
 * > 供給元は問わない。フェイクのサンプルでも、サーバから取ったものでもよい。
 *
 * つまり一覧・アルバム・アーティスト・フォルダ木の導出は**1行も書き足さずに済む。**
 * ここが足すのは「`Track` をどこから作るか」だけで、それは [LocalLibraryScanner] の仕事。
 *
 * サーバ版（`ServerLibraryRepository`）との違いは2つだけ。
 *
 * | | サーバ版 | こちら |
 * |---|---|---|
 * | [sync] | HTTP で全件取得 | **置き場を歩く**（docs/adr/0070 決定9。歩き方は docs/adr/0076 決定3） |
 * | [getTrack] | 手元に無ければ問い合わせる | **手元に無ければ無い。** 問い合わせ先が無い |
 */
class LocalLibraryRepository(
    /**
     * 音源の置き場を歩く手（docs/adr/0076 決定3）。
     *
     * **パスを受けない。** Android はパスでは歩けないので
     * （スコープドストレージ）、歩き方ごと外から渡す。
     */
    private val walker: AudioFileWalker,
    /**
     * 索引を引くときのキー（docs/adr/0070 決定9）。
     *
     * **置き場を一意に表すもの。** Windows は根のパス、Android は SAF の tree URI。
     * 置き場を変えたら索引も別物として扱われる（同じキーなら前回の結果が効く）。
     */
    private val indexKey: String,
    private val scanner: LocalLibraryScanner = LocalLibraryScanner(),
    /**
     * 読み直しを省くための索引（docs/adr/0070 決定9）。
     *
     * **既定は何も覚えない。** 索引は早道であって、
     * 無くても結果は同じになる（全件読み直すだけ）。
     */
    private val index: ScanIndexStore = NoScanIndex,
    private val library: InMemoryLibrary = InMemoryLibrary(),
) : LibraryRepository {

    override fun observeFolderTree(): Flow<FolderTree> = library.observeFolderTree()

    override fun observeArtists(): Flow<List<Artist>> = library.observeArtists()

    override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> = library.observeAlbums(filter)

    override fun observeTracks(albumId: AlbumId): Flow<List<Track>> = library.observeTracks(albumId)

    override fun observeAllTracks(): Flow<List<Track>> = library.observeAllTracks()

    /**
     * **問い合わせ先が無い。** 手元に無ければ無い。
     *
     * サーバ版は同期の取りこぼしを `GET /tracks/{id}` で拾えるが、
     * こちらで同じことをするなら**フォルダを歩き直す**ことになる。
     * 1曲のために全件を舐めるのは割に合わないので、素直に無いと答える。
     */
    override suspend fun getTrack(id: TrackId): AppResult<Track> =
        library.find(id)
            ?.let { AppResult.Success(it) }
            ?: AppResult.Failure(AppError.NotFound("曲 ${id.value}"))

    /**
     * 歩き直す。**入出力なので `Dispatchers.IO` へ逃がす。**
     *
     * 呼ぶのは起動時と、設定から「取り込み直す」を押したとき
     * （サーバ版の `SyncLibraryUseCase` と同じ入口を通る）。
     */
    override suspend fun sync(): AppResult<SyncSummary> = withContext(Dispatchers.IO) {
        val startedAt = System.nanoTime()
        val previous = index.read(indexKey)

        val scanned = runCatching { scanner.scan(walker, previous) }.getOrElse {
            return@withContext AppResult.Failure(AppError.Unexpected("音源を読み取れません: ${it.message}"))
        }

        val tracks = scanned.map { it.track }
        val removed = (library.tracks.value.map { it.id }.toSet() - tracks.map { it.id }.toSet()).size

        library.replaceAll(tracks)
        // **書くのは読み終えた後。** 途中で落ちたら索引は前のままで、次回読み直すだけ。
        index.write(indexKey, scanned)

        /*
         * **走査にかかった時間を残す**（docs/adr/0076 決定10）。
         *
         * 「遅い」という報告を受けたときに、歩くのが遅いのか
         * タグを読み直しているのかを切り分ける手掛かりになる。
         * 索引が効いていれば `読み直し` が 0 になる。
         */
        val reused = scanned.count { previous.contains(it) }
        println(
            "[scan] ${tracks.size} 曲 / ${(System.nanoTime() - startedAt) / 1_000_000} ms " +
                "（索引から再利用 $reused 曲・読み直し ${tracks.size - reused} 曲）",
        )

        AppResult.Success(SyncSummary(updatedCount = tracks.size, deletedCount = removed))
    }

    /** 出所を切り替えるときに呼ぶ。**曲目を抱えたまま別の出所へ移らない。** */
    override suspend fun clearCache() {
        library.clear()
    }
}
