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
import java.nio.file.Path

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
 * | [sync] | HTTP で全件取得 | **フォルダを歩く**（docs/adr/0070 決定9） |
 * | [getTrack] | 手元に無ければ問い合わせる | **手元に無ければ無い。** 問い合わせ先が無い |
 */
class LocalLibraryRepository(
    private val root: Path,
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
        val key = root.toString()

        val scanned = runCatching { scanner.scan(root, index.read(key)) }.getOrElse {
            return@withContext AppResult.Failure(AppError.Unexpected("音源を読み取れません: ${it.message}"))
        }

        val tracks = scanned.map { it.track }
        val removed = (library.tracks.value.map { it.id }.toSet() - tracks.map { it.id }.toSet()).size

        library.replaceAll(tracks)
        // **書くのは読み終えた後。** 途中で落ちたら索引は前のままで、次回読み直すだけ。
        index.write(key, scanned)

        AppResult.Success(SyncSummary(updatedCount = tracks.size, deletedCount = removed))
    }

    /** 出所を切り替えるときに呼ぶ。**曲目を抱えたまま別の出所へ移らない。** */
    override suspend fun clearCache() {
        library.clear()
    }
}
