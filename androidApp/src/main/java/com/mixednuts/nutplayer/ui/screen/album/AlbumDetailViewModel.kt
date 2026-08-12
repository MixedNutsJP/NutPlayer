package com.mixednuts.nutplayer.ui.screen.album

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.usecase.GetAlbumDetailUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayAlbumUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import com.mixednuts.nutplayer.ui.navigation.RouteArgumentCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AlbumDetailUiState {
    data object Loading : AlbumDetailUiState
    data class Ready(val tracks: List<Track>) : AlbumDetailUiState
}

@HiltViewModel
class AlbumDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getAlbumDetail: GetAlbumDetailUseCase,
    private val playAlbum: PlayAlbumUseCase,
) : ViewModel() {

    val albumId: AlbumId = AlbumId(
        RouteArgumentCodec.decode(
            requireNotNull(savedStateHandle.get<String>(Destination.AlbumDetail.ARG_ALBUM_ID)) {
                "albumId is required to open the album screen"
            },
        ),
    )

    val state: StateFlow<AlbumDetailUiState> = getAlbumDetail(albumId)
        .map<List<Track>, AlbumDetailUiState> { AlbumDetailUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AlbumDetailUiState.Loading)

    /** 再生の起点は PlayAlbumUseCase に一本化してある。 */
    fun play(startAt: TrackId? = null) {
        viewModelScope.launch { playAlbum(albumId, startAt) }
    }

    /** シャッフルを ON にして、無作為な曲から始める。 */
    fun playShuffled() {
        viewModelScope.launch { playAlbum(albumId, shuffled = true) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
