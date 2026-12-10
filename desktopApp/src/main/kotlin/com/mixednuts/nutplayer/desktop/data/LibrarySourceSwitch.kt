package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest

/**
 * 出所ごとの部品をひとまとめにしたもの（docs/adr/0070 決定1・2）。
 *
 * **オンラインとオフラインで中身が丸ごと入れ替わる。**
 * 入れ物が別なので、id が衝突しても同じ表に並ばない（決定2）。
 */
class LibraryParts(
    val library: LibraryRepository,
    val audioSources: AudioSourceFactory,
    val playlists: PlaylistRepository,
)

/**
 * 出所の切り替えを1か所に閉じる（docs/adr/0070 決定1・5）。
 *
 * ## なぜ差し替えの器が要るか
 *
 * `DesktopPlayer` も `LibraryPresenter` も `PlaylistPresenter` も、
 * **組み立てのときに受け取った実装を握り続ける。**
 * 出所を変えるたびに全部を作り直すなら窓ごと畳むことになるので、
 * **握らせるのはこの器にして、中身だけ入れ替える。**
 *
 * 利用者から見た動きは決定1 のとおりで、**常にどちらか一方しか見えない。**
 * 器があることで混ざるわけではない。
 */
class LibrarySourceSwitch(initial: LibraryParts) {

    private val parts = MutableStateFlow(initial)

    val current: LibraryParts get() = parts.value

    /** 中身を入れ替える。**呼ぶ前に再生を止めること**（docs/adr/0070 決定5）。 */
    fun replaceWith(next: LibraryParts) {
        parts.value = next
    }

    /**
     * 画面と使いどころへ渡す [LibraryRepository]。
     *
     * `observe` 系は**出所が変わると流し直す**（[flatMapLatest]）。
     * 繋ぎ替えないと、切り替えた後も前の出所の一覧が出たままになる。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val library: LibraryRepository = object : LibraryRepository {

        override fun observeFolderTree(): Flow<FolderTree> =
            parts.flatMapLatest { it.library.observeFolderTree() }

        override fun observeArtists(): Flow<List<Artist>> =
            parts.flatMapLatest { it.library.observeArtists() }

        override fun observeAlbums(filter: AlbumFilter): Flow<List<Album>> =
            parts.flatMapLatest { it.library.observeAlbums(filter) }

        override fun observeTracks(albumId: AlbumId): Flow<List<Track>> =
            parts.flatMapLatest { it.library.observeTracks(albumId) }

        override fun observeAllTracks(): Flow<List<Track>> =
            parts.flatMapLatest { it.library.observeAllTracks() }

        override suspend fun getTrack(id: TrackId): AppResult<Track> = current.library.getTrack(id)

        override suspend fun sync(): AppResult<SyncSummary> = current.library.sync()

        override suspend fun clearCache() = current.library.clearCache()
    }

    /**
     * 再生エンジンへ渡す [AudioSourceFactory]。
     *
     * **`DesktopPlayer` は出所を知らない。** 開く先が HTTP か手元のファイルかは
     * ここで決まる（docs/adr/0040 の「プラットフォームと供給元の分かれ目」）。
     */
    val audioSources: AudioSourceFactory = object : AudioSourceFactory {
        override fun open(track: Track): AudioSource? = current.audioSources.open(track)
    }

    /**
     * 画面へ渡す [PlaylistRepository]。
     *
     * **入れ物が出所ごとに分かれている**（決定2）。
     * オンラインで作ったプレイリストはオフラインでは見えない。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val playlists: PlaylistRepository = object : PlaylistRepository {

        override fun observePlaylists(): Flow<List<PlaylistSummary>> =
            parts.flatMapLatest { it.playlists.observePlaylists() }

        override fun observePlaylist(id: PlaylistId): Flow<Playlist?> =
            parts.flatMapLatest { it.playlists.observePlaylist(id) }

        override suspend fun create(name: String): PlaylistId = current.playlists.create(name)

        override suspend fun rename(id: PlaylistId, name: String) = current.playlists.rename(id, name)

        override suspend fun delete(id: PlaylistId) = current.playlists.delete(id)

        override suspend fun addTracks(id: PlaylistId, tracks: List<Track>) =
            current.playlists.addTracks(id, tracks)

        override suspend fun removeEntry(id: PlaylistId, position: Int) =
            current.playlists.removeEntry(id, position)

        override suspend fun move(id: PlaylistId, from: Int, to: Int) =
            current.playlists.move(id, from, to)
    }
}
