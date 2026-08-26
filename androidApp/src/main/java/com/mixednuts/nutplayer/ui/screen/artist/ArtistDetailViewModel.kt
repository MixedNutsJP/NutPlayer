package com.mixednuts.nutplayer.ui.screen.artist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.usecase.ObserveAlbumsUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayArtistUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import com.mixednuts.nutplayer.ui.navigation.RouteArgumentCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ArtistDetailUiState {
    data object Loading : ArtistDetailUiState
    data class Ready(val albums: List<Album>) : ArtistDetailUiState
}

/**
 * アルバムアーティスト配下のアルバム一覧。
 *
 * data 層の追加は要らない。既存の [ObserveAlbumsUseCase] を絞り込んで使うだけで足りる。
 */
@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeAlbums: ObserveAlbumsUseCase,
    private val playArtist: PlayArtistUseCase,
) : ViewModel() {

    val artistName: ArtistName = ArtistName(
        RouteArgumentCodec.decode(
            requireNotNull(savedStateHandle.get<String>(Destination.ArtistDetail.ARG_ARTIST_NAME)) {
                "artistName is required to open the artist screen"
            },
        ),
    )

    val state: StateFlow<ArtistDetailUiState> = observeAlbums(AlbumFilter.ByArtist(artistName))
        .map<List<Album>, ArtistDetailUiState> { ArtistDetailUiState.Ready(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            ArtistDetailUiState.Loading,
        )

    /**
     * このアーティストの曲をまとめて（docs/adr/0058）。
     *
     * **アルバムへ入らずに始められるようにする。** これまではアルバムを1つ選んで
     * 初めて「再生」「シャッフル再生」に届いた。
     */
    fun play() {
        viewModelScope.launch { playArtist(artistName) }
    }

    fun playShuffled() {
        viewModelScope.launch { playArtist(artistName, shuffled = true) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
