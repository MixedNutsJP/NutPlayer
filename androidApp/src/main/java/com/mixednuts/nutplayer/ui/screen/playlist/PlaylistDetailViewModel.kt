package com.mixednuts.nutplayer.ui.screen.playlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.usecase.DeletePlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.MovePlaylistEntryUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.RemovePlaylistEntryUseCase
import com.mixednuts.nutplayer.domain.usecase.RenamePlaylistUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import com.mixednuts.nutplayer.ui.navigation.RouteArgumentCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PlaylistDetailUiState {
    data object Loading : PlaylistDetailUiState

    /** 削除した直後に戻るで再訪される経路があるため、明示的な状態を持つ。 */
    data object NotFound : PlaylistDetailUiState

    data class Ready(val playlist: Playlist) : PlaylistDetailUiState
}

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: PlaylistRepository,
    private val renamePlaylist: RenamePlaylistUseCase,
    private val deletePlaylist: DeletePlaylistUseCase,
    private val removeEntry: RemovePlaylistEntryUseCase,
    private val moveEntry: MovePlaylistEntryUseCase,
    private val playPlaylist: PlayPlaylistUseCase,
) : ViewModel() {

    private val playlistId: PlaylistId = PlaylistId(
        requireNotNull(savedStateHandle.get<String>(Destination.PlaylistDetail.ARG_PLAYLIST_ID)) {
            "${Destination.PlaylistDetail.ARG_PLAYLIST_ID} が route にありません"
        }.let { RouteArgumentCodec.decode(it).toLong() },
    )

    val state: StateFlow<PlaylistDetailUiState> =
        repository.observePlaylist(playlistId)
            .map { playlist ->
                if (playlist == null) {
                    PlaylistDetailUiState.NotFound
                } else {
                    PlaylistDetailUiState.Ready(playlist)
                }
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                PlaylistDetailUiState.Loading,
            )

    fun onRename(name: String) {
        viewModelScope.launch { renamePlaylist(playlistId, name) }
    }

    fun onDelete() {
        viewModelScope.launch { deletePlaylist(playlistId) }
    }

    fun onRemoveEntry(position: Int) {
        viewModelScope.launch { removeEntry(playlistId, position) }
    }

    fun onMove(from: Int, to: Int) {
        viewModelScope.launch { moveEntry(playlistId, from, to) }
    }

    fun onPlay(startAtPosition: Int) {
        viewModelScope.launch { playPlaylist(playlistId, startAtPosition) }
    }

    /** シャッフルを ON にして、無作為な曲から始める。 */
    fun onPlayShuffled() {
        viewModelScope.launch { playPlaylist(playlistId, shuffled = true) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
