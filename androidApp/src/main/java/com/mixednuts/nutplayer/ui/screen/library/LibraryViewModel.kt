package com.mixednuts.nutplayer.ui.screen.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.Artist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ObserveAlbumsUseCase
import com.mixednuts.nutplayer.domain.usecase.ObserveArtistsUseCase
import com.mixednuts.nutplayer.domain.usecase.CreatePlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ObservePlaylistsUseCase
import com.mixednuts.nutplayer.domain.folder.FolderTree
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.usecase.ObserveFolderUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayFolderUseCase
import com.mixednuts.nutplayer.domain.repository.SyncSummary
import com.mixednuts.nutplayer.domain.usecase.SyncLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryUiState {
    data object Loading : LibraryUiState
    data class Ready(
        val artists: List<Artist>,
        val albums: List<Album>,
        val folders: FolderTree,
        val playlists: List<PlaylistSummary>,
    ) : LibraryUiState
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    observeArtists: ObserveArtistsUseCase,
    observeAlbums: ObserveAlbumsUseCase,
    observeFolders: ObserveFolderUseCase,
    observePlaylists: ObservePlaylistsUseCase,
    private val createPlaylist: CreatePlaylistUseCase,
    private val playFolder: PlayFolderUseCase,
    private val syncLibrary: SyncLibraryUseCase,
) : ViewModel() {

    /**
     * キャッシュを購読する。ネットワークの成否に関わらず即座に値が来るため、
     * 起動時に往復を待たずに画面が出る（docs/02-basic-design.md §4.1）。
     *
     * 表示していないタブのデータも流すが、実測は series 45 / artists 71 / albums 204 行で
     * Room の集約は数ミリ秒。タブ切替のたびに購読し直すと Loading が挟まる方が体感が悪い。
     */
    val state: StateFlow<LibraryUiState> =
        combine(
            observeArtists(),
            observeAlbums(),
            observeFolders(),
            observePlaylists(),
        ) { artists, albums, folders, playlists ->
            LibraryUiState.Ready(artists, albums, folders, playlists)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState.Loading)

    private val createdPlaylistState = MutableStateFlow<PlaylistId?>(null)

    /**
     * 新規作成した直後の遷移先。**画面が消費したら null に戻す。**
     * StateFlow に残すと、戻ってきたときに再遷移してしまう。
     */
    val createdPlaylist: StateFlow<PlaylistId?> = createdPlaylistState.asStateFlow()

    fun onCreatePlaylist(name: String) {
        viewModelScope.launch {
            createdPlaylistState.value = createPlaylist(name)
        }
    }

    fun onCreatedPlaylistHandled() {
        createdPlaylistState.value = null
    }

    private val syncErrorState = MutableStateFlow<AppError?>(null)

    /** 同期の失敗。キャッシュは表示したままバナーで知らせる。 */
    val syncError: StateFlow<AppError?> = syncErrorState.asStateFlow()

    private val refreshingState = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = refreshingState.asStateFlow()

    private val syncNoticeState = MutableStateFlow<String?>(null)

    /**
     * 同期の結果（docs/adr/0061 決定2）。
     *
     * **成功しても黙らない。** 何も言わないと「押したが何も起きない」と区別が付かない。
     * 件数が変わらなければ「増えていない」ことが分かる。
     */
    val syncNotice: StateFlow<String?> = syncNoticeState.asStateFlow()

    private val selectedTabState = MutableStateFlow(LibraryTab.ARTISTS)
    val selectedTab: StateFlow<LibraryTab> = selectedTabState.asStateFlow()

    private val folderScrollState = MutableStateFlow<Map<String, FolderScroll>>(emptyMap())

    /**
     * フォルダごとのスクロール位置。
     *
     * **記録しないと、戻るたびに一番上へ飛ぶ。** 45件の一覧を下までたどって
     * フォルダを開き、戻ったらまた最上位から探し直すことになる。
     *
     * ViewModel に置くのは、タブを切り替えて戻ったときにも保つため。
     */
    val folderScroll: StateFlow<Map<String, FolderScroll>> = folderScrollState.asStateFlow()

    fun onFolderScrollRecorded(path: String, scroll: FolderScroll) {
        folderScrollState.update { it + (path to scroll) }
    }

    /**
     * 復元用の読み出し。**Flow ではなく値で返す。**
     * スクロールのたびに再コンポーズさせない（復元は潜る/戻る瞬間だけ要る）。
     */
    fun folderScrollOf(path: String): FolderScroll? = folderScrollState.value[path]

    private val folderPathState = MutableStateFlow("")

    /**
     * 今いるフォルダ。ルートは空文字。
     *
     * **ViewModel に置くのは、タブを切り替えて戻ったときに位置を保つため。**
     * Composable に閉じると、アルバムタブを見て戻るたびに最上位へ falls back する。
     */
    val folderPath: StateFlow<String> = folderPathState.asStateFlow()

    /**
     * フォルダの曲をタップ。**そのフォルダをキューに載せてから**再生する。
     * 1曲だけ鳴らすと次が続かず、ファイルブラウザとしての期待に反する。
     */
    fun onFolderTrackClick(trackId: TrackId) {
        viewModelScope.launch { playFolder(folderPathState.value, trackId) }
    }

    /**
     * 今いるフォルダ**以下の全曲**を頭から再生する（docs/adr/0059）。
     *
     * シャッフルと**同じ集合**を載せる。2つのボタンで対象が違うことにしない。
     * 最上位（`path` が空）ならライブラリ全体になる。
     */
    fun onFolderPlay() {
        viewModelScope.launch { playFolder(folderPathState.value) }
    }

    /** 今いるフォルダ**以下の全曲**をシャッフルして再生する。 */
    fun onFolderShuffle() {
        viewModelScope.launch { playFolder(folderPathState.value, shuffled = true) }
    }

    fun onFolderEnter(path: String) {
        folderPathState.value = path
    }

    /** 1段上がる。上がれなければ false を返し、画面が戻るキーを消費しない。 */
    fun onFolderUp(): Boolean {
        val current = folderPathState.value
        if (current.isEmpty()) return false
        folderPathState.value = current.substringBeforeLast('/', missingDelimiterValue = "")
        return true
    }

    init {
        refresh()
    }

    fun onTabSelected(tab: LibraryTab) {
        selectedTabState.value = tab
    }

    /**
     * ライブラリを取り込み直す（docs/adr/0061）。
     *
     * **二重に走らせない。** 押している間は画面側で押せなくするが、
     * ここでも見ておく（起動直後の自動実行と重なりうる）。
     */
    fun refresh() {
        if (refreshingState.value) return

        viewModelScope.launch {
            refreshingState.value = true
            syncNoticeState.value = null
            when (val result = syncLibrary()) {
                is AppResult.Success -> {
                    syncErrorState.value = null
                    syncNoticeState.value = describe(result.value)
                }

                is AppResult.Failure -> syncErrorState.value = result.error
            }
            refreshingState.value = false
        }
    }

    fun dismissNotice() {
        syncNoticeState.value = null
    }

    /**
     * 取り込んだ結果の文言。
     *
     * **差分同期なので「増えた数」ではなく「変わった数」。**
     * タグを直しただけの曲も更新に数えられる。
     */
    private fun describe(summary: SyncSummary): String = when {
        summary.updatedCount == 0 && summary.deletedCount == 0 -> "変更はありませんでした"
        summary.deletedCount == 0 -> "${summary.updatedCount} 曲を取り込みました"
        else -> "${summary.updatedCount} 曲を取り込み、${summary.deletedCount} 曲を消しました"
    }

    fun dismissError() {
        syncErrorState.value = null
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
