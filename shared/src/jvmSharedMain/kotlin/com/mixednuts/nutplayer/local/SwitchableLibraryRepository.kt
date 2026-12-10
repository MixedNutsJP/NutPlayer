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
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest

/**
 * 中身を入れ替えられる [LibraryRepository]（docs/adr/0070 決定1、docs/adr/0076 決定7）。
 *
 * ## なぜ差し替えの器が要るか
 *
 * 画面も再生も、**組み立てのときに受け取った実装を握り続ける。**
 * 出所を変えるたびに全部を作り直すなら画面ごと畳むことになるので、
 * **握らせるのはこの器にして、中身だけ入れ替える。**
 *
 * 利用者から見た動きは決定1 のとおりで、**常にどちらか一方しか見えない。**
 * 器があることで混ざるわけではない。
 *
 * ## 両プラットフォームで使う
 *
 * Windows は `LibrarySourceSwitch` が、Android は Hilt が束縛する。
 * **`observe` 系の繋ぎ替えの規則を2つ書く理由が無い**のでここへ置いた。
 *
 * `AudioSourceFactory` と `PlaylistRepository` の差し替えは**ここに入れない。**
 * Android は再生が Media3、プレイリストが Room で、
 * **Windows とは部品の構成が違う**（docs/adr/0076 決定6）。
 */
class SwitchableLibraryRepository(initial: LibraryRepository) : LibraryRepository {

    private val delegate = MutableStateFlow(initial)

    val current: LibraryRepository get() = delegate.value

    /** 中身を入れ替える。**呼ぶ前に再生を止めること**（docs/adr/0070 決定5）。 */
    fun replaceWith(next: LibraryRepository) {
        delegate.value = next
    }

    /*
     * `observe` 系は**出所が変わると流し直す**（flatMapLatest）。
     * 繋ぎ替えないと、切り替えた後も前の出所の一覧が出たままになる。
     */

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFolderTree(): Flow<FolderTree> =
        delegate.flatMapLatest { it.observeFolderTree() }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeArtists(): Flow<List<Artist>> =
        delegate.flatMapLatest { it.observeArtists() }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> =
        delegate.flatMapLatest { it.observeAlbums(filter) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTracks(albumId: AlbumId): Flow<List<Track>> =
        delegate.flatMapLatest { it.observeTracks(albumId) }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAllTracks(): Flow<List<Track>> =
        delegate.flatMapLatest { it.observeAllTracks() }

    /*
     * 一度きりの呼び出しは**そのときの中身へ渡すだけ。**
     * 途中で切り替わったら次の呼び出しから新しい方へ行く。
     */

    override suspend fun getTrack(id: TrackId): AppResult<Track> = current.getTrack(id)

    override suspend fun sync(): AppResult<SyncSummary> = current.sync()

    override suspend fun clearCache() = current.clearCache()
}
