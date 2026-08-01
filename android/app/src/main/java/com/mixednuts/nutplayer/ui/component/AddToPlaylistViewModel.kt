package com.mixednuts.nutplayer.ui.component

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.usecase.AddTracksToPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.CreatePlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ObservePlaylistsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 追加先の選択と書き込み。
 *
 * **書き込みは [appScope] で走らせる。** シートは選んだ直後に閉じるので、
 * `viewModelScope` だと ViewModel ごと破棄されて書き込みが取り消される
 * （EQ/FX の設定保存で同じ壊れ方をした）。
 */
@HiltViewModel
class AddToPlaylistViewModel @Inject constructor(
    observePlaylists: ObservePlaylistsUseCase,
    private val addTracks: AddTracksToPlaylistUseCase,
    private val createPlaylist: CreatePlaylistUseCase,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val playlists: StateFlow<List<PlaylistSummary>> = observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun add(id: PlaylistId, tracks: suspend () -> List<Track>, onDone: () -> Unit) {
        onDone()
        appScope.launch { addTracks(id, tracks()) }
    }

    fun createAndAdd(name: String, tracks: suspend () -> List<Track>, onDone: () -> Unit) {
        onDone()
        appScope.launch { addTracks(createPlaylist(name), tracks()) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
