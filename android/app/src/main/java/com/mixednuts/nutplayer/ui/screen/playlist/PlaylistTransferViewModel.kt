package com.mixednuts.nutplayer.ui.screen.playlist

import androidx.lifecycle.ViewModel
import com.mixednuts.nutplayer.di.ApplicationScope
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.playlist.ImportReport
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ExportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ImportPlaylistUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 転送の結果。**成功も失敗も画面に出す。** */
sealed interface TransferState {
    data object Idle : TransferState
    data object Working : TransferState
    data class Imported(val report: ImportReport) : TransferState
    data class Exported(val playlistName: String) : TransferState
    data class Failed(val error: AppError) : TransferState
}

/**
 * M3U の読み書き。インポートとエクスポートで画面が違うので、
 * **ViewModel を分けずに1つにまとめる**（状態の形が同じで、片方しか同時に動かない）。
 *
 * **実行は [appScope]。** ファイル選択のダイアログから戻る過程で
 * 画面が再生成されることがあり、`viewModelScope` だと書き込みが取り消される。
 */
@HiltViewModel
class PlaylistTransferViewModel @Inject constructor(
    private val importPlaylist: ImportPlaylistUseCase,
    private val exportPlaylist: ExportPlaylistUseCase,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val transferState = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = transferState.asStateFlow()

    fun onFileChosenForImport(source: DocumentRef) {
        transferState.value = TransferState.Working
        appScope.launch {
            transferState.value = when (val result = importPlaylist(source)) {
                is AppResult.Success -> TransferState.Imported(result.value)
                is AppResult.Failure -> TransferState.Failed(result.error)
            }
        }
    }

    fun onFileChosenForExport(id: PlaylistId, playlistName: String, target: DocumentRef) {
        transferState.value = TransferState.Working
        appScope.launch {
            transferState.value = when (val result = exportPlaylist(id, target)) {
                is AppResult.Success -> TransferState.Exported(playlistName)
                is AppResult.Failure -> TransferState.Failed(result.error)
            }
        }
    }

    /** 保存ダイアログの既定ファイル名。取れなければ呼び出し側が既定を使う。 */
    fun suggestFileName(id: PlaylistId, onReady: (String) -> Unit) {
        appScope.launch { onReady(exportPlaylist.suggestedFileNameOf(id)) }
    }

    fun onResultHandled() {
        transferState.value = TransferState.Idle
    }
}
