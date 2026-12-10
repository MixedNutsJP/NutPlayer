package com.mixednuts.nutplayer.desktop.ui.library

import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.usecase.ObserveAlbumsUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveArtistsUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveFolderUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayAlbumUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayArtistUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayFolderUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import com.mixednuts.nutplayer.desktop.audio.PlayableFormats
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * ライブラリ画面の状態を持つ。
 *
 * **`ViewModel` と名乗らない。** `androidx.lifecycle.ViewModel` を継承しておらず、
 * 生存期間はウィンドウに紐づく [CoroutineScope] が決める。
 * 名前を借りると「`onCleared()` が呼ばれる」等の期待が付いてくるので避ける。
 *
 * 責務は Android 版の ViewModel と同じで、**UiState の保持と UseCase の呼び出しだけ**
 * （docs/06 §2.1）。Repository の生の口を触るのは曲一覧の購読だけに留めている。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryPresenter(
    observeArtists: ObserveArtistsUseCase,
    observeAlbums: ObserveAlbumsUseCase,
    observeFolder: ObserveFolderUseCase,
    private val library: LibraryRepository,
    private val playAlbumUseCase: PlayAlbumUseCase,
    private val playArtistUseCase: PlayArtistUseCase,
    private val playFolderUseCase: PlayFolderUseCase,
    private val scope: CoroutineScope,
) {
    /**
     * 画面に1行だけ出す知らせ（docs/adr/0070 決定10）。
     *
     * いまは「非対応フォーマットです」だけが入る。
     */
    private val _notice = MutableStateFlow<String?>(null)

    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val selectedAlbum = MutableStateFlow<Album?>(null)

    /** 一覧を絞っているアーティスト。null なら全件（docs/adr/0047）。 */
    private val artistFilter = MutableStateFlow<ArtistName?>(null)

    /** いま開いているフォルダ。ルートは空文字。 */
    private val folderPath = MutableStateFlow("")

    /**
     * 絞り込みを変えるたびに購読し直す。
     *
     * **アルバム一覧を全件持って画面側で絞らない。** 絞り込みの規則が
     * `InMemoryLibrary` と画面の2箇所に散る（docs/adr/0042 決定1 と同じ考え方）。
     */
    private val albums: StateFlow<List<Album>> = artistFilter
        .flatMapLatest { artist ->
            observeAlbums(artist?.let(AlbumFilter::ByArtist) ?: AlbumFilter.All)
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val selection: StateFlow<SelectedAlbum?> = selectedAlbum
        .flatMapLatest { album ->
            if (album == null) {
                flowOf(null)
            } else {
                // 曲一覧はアルバムを選んだときだけ購読する。
                // 全件を持ち歩くと、アルバムが増えたときにそのまま効いてくる。
                library.observeTracks(album.id).map { tracks ->
                    SelectedAlbum(id = album.id, title = album.title, tracks = tracks)
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * いま開いているフォルダの中身。
     *
     * **木は1度組めば全階層に使える**ので、潜るたびに購読し直さない
     * （[ObserveFolderUseCase] の但し書き）。パスだけを掛け合わせる。
     */
    private val folder: StateFlow<FolderBrowse> =
        combine(observeFolder(), folderPath) { tree, path ->
            FolderBrowse.of(path, tree::childrenOf)
        }.stateIn(scope, SharingStarted.Eagerly, FolderBrowse.Root)

    val uiState: StateFlow<LibraryUiState> =
        combine(observeArtists(), albums, selection, artistFilter, folder) { artists, albums, selected, artist, folder ->
            LibraryUiState.Ready(
                artists = artists,
                selectedArtist = artist,
                albums = albums,
                selected = selected,
                folder = folder,
            )
        }.stateIn(
            scope = scope,
            // ウィンドウが開いている間だけ生きるので、購読者を待たずに始めてよい。
            started = SharingStarted.Eagerly,
            initialValue = LibraryUiState.Loading,
        )

    fun selectAlbum(album: Album) {
        selectedAlbum.value = album
    }

    /**
     * アーティストで一覧を絞る。**同じ人をもう一度選ぶと絞り込みを外す。**
     *
     * 「すべて」の行を先頭に置くやり方は採らない。
     * **アルバム軸がまさに全アルバムの一覧**なので、同じものが2箇所にできる（docs/adr/0047）。
     */
    fun selectArtist(artist: Artist) {
        artistFilter.value = artist.name.takeIf { it != artistFilter.value }
        selectedAlbum.value = null
    }

    /** 軸を切り替えたときに呼ぶ。**絞り込みも選択も持ち越さない。** */
    fun resetSelection() {
        selectedAlbum.value = null
        artistFilter.value = null
    }

    /** フォルダを開く。ルートは空文字。 */
    fun openFolder(path: String) {
        folderPath.value = path
    }

    /**
     * 選択中のアルバムを、その曲から再生する。
     *
     * `shared` の [PlayAlbumUseCase] をそのまま使う。**Android 版と同じ経路**で、
     * 違うのは注入されている `PlaybackController` の実装だけ。
     */
    fun play(albumId: AlbumId, startAt: TrackId) {
        scope.launch {
            // **鳴らせない形式は手前で断る**（docs/adr/0070 決定10）。
            if (refuseIfUnsupported(startAt)) return@launch
            playAlbumUseCase(albumId, startAt = startAt)
        }
    }

    /**
     * アルバムをまるごと（docs/adr/0058）。
     *
     * **1曲目を押させない。** 曲を選ばずに「このアルバムを聴く」ができないと、
     * シャッフルに至っては始める手段が無い。
     */
    fun playAlbum(albumId: AlbumId, shuffled: Boolean) {
        scope.launch { playAlbumUseCase(albumId, shuffled = shuffled) }
    }

    /**
     * アーティストの曲をまとめて（docs/adr/0058）。
     *
     * アルバムを跨ぐ。並びは画面のアルバム一覧と同じ（[PlayArtistUseCase]）。
     */
    fun playArtist(artist: ArtistName, shuffled: Boolean) {
        scope.launch { playArtistUseCase(artist, shuffled = shuffled) }
    }

    /**
     * フォルダの曲を再生する。[startAt] を渡すとその曲から。
     *
     * **1曲だけ鳴らして終わりにしない。** そのフォルダ以下が続けて鳴る
     * （[PlayFolderUseCase]）。ファイルブラウザとしての期待に合わせる。
     */
    fun playFolder(path: String, startAt: TrackId? = null, shuffled: Boolean = false) {
        scope.launch {
            if (startAt != null && refuseIfUnsupported(startAt)) return@launch
            playFolderUseCase(path, startAt = startAt, shuffled = shuffled)
        }
    }

    /**
     * 鳴らせない曲なら断って true（docs/adr/0070 決定10）。
     *
     * **押してから分かるのではなく、押した時点で理由を出す。**
     * 黙って何も起きないと、壊れているのか対応していないのかが分からない。
     *
     * まとめ再生（アルバム・アーティスト・フォルダ）では**止めない。**
     * 1曲が非対応でも残りは鳴るので、そこで止めると巻き添えになる
     * （開けない曲は再生エンジンが飛ばす）。
     */
    private suspend fun refuseIfUnsupported(trackId: TrackId): Boolean {
        val track = (library.getTrack(trackId) as? AppResult.Success)?.value ?: return false
        if (PlayableFormats.supports(track)) return false

        _notice.value = PlayableFormats.unsupportedMessage(track)
        return true
    }

    /** 読んだら消す。**出しっぱなしにしない。** */
    fun dismissNotice() {
        _notice.value = null
    }

    /**
     * フォルダ配下の曲（docs/adr/0055 の追記）。プレイリストへ入れるために使う。
     *
     * **[playFolder] と同じ集合を返す。** 直下の曲だけを返すと
     * 「再生した曲数と入った曲数が違う」ことになり、どちらが正しいのか分からなくなる。
     */
    suspend fun tracksUnder(path: String): List<Track> =
        library.observeFolderTree().first().tracksUnder(path)
}
