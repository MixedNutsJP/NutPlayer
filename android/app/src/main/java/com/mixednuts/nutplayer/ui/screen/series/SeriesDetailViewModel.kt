package com.mixednuts.nutplayer.ui.screen.series

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.model.Album
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.SeriesName
import com.mixednuts.nutplayer.domain.usecase.ObserveAlbumsUseCase
import com.mixednuts.nutplayer.ui.navigation.Destination
import com.mixednuts.nutplayer.ui.navigation.RouteArgumentCodec
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface SeriesDetailUiState {

    data object Loading : SeriesDetailUiState

    data class Ready(val albums: List<Album>) : SeriesDetailUiState {

        /** 配下のアーティスト。アルバムは album_artist 順に並ぶので distinct で足りる。 */
        val artists: List<ArtistName> = albums.map { it.albumArtist }.distinct()

        /**
         * アーティストのチップ行を出すか。
         *
         * 45 シリーズ中 38 は1組だけで、そこに行を1つ出しても情報が増えない。
         * この判定を画面側の `if` に書くと Composable が状態を解釈することになるため
         * ここに置く（docs/06 §2.1）。
         */
        val showsArtistChips: Boolean = artists.size > 1
    }
}

/**
 * シリーズ配下のアルバム一覧。
 *
 * 本体をアルバムにしてあるのは、アーティストを1段挟むと 38/45 で
 * 「1行しかない一覧」を経由することになるため（docs/adr/0011）。
 */
@HiltViewModel
class SeriesDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeAlbums: ObserveAlbumsUseCase,
) : ViewModel() {

    val series: SeriesName = SeriesName(
        RouteArgumentCodec.decode(
            requireNotNull(savedStateHandle.get<String>(Destination.SeriesDetail.ARG_SERIES)) {
                "series is required to open the series screen"
            },
        ),
    )

    val state: StateFlow<SeriesDetailUiState> = observeAlbums(AlbumFilter.BySeries(series))
        .map<List<Album>, SeriesDetailUiState> { SeriesDetailUiState.Ready(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            SeriesDetailUiState.Loading,
        )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
