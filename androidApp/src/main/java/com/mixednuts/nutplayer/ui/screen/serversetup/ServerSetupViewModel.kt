package com.mixednuts.nutplayer.ui.screen.serversetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.repository.AppSettings
import com.mixednuts.nutplayer.domain.repository.SettingsRepository
import com.mixednuts.nutplayer.domain.usecase.LogOutUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ServerSetupStatus {
    data object Editing : ServerSetupStatus
    data class Invalid(val message: String) : ServerSetupStatus
    data object Saving : ServerSetupStatus
    data object Configured : ServerSetupStatus
}

data class ServerSetupUiState(
    val url: String = AppSettings.SUGGESTED_SERVER_BASE_URL,
    val status: ServerSetupStatus = ServerSetupStatus.Editing,
)

@HiltViewModel
class ServerSetupViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val logOut: LogOutUseCase,
) : ViewModel() {

    private val uiState = MutableStateFlow(ServerSetupUiState())
    val state: StateFlow<ServerSetupUiState> = uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = settingsRepository.observeSettings().first().serverBaseUrl
            if (saved.isNotBlank()) uiState.update { it.copy(url = saved) }
        }
    }

    fun onUrlChange(value: String) {
        uiState.update { it.copy(url = value, status = ServerSetupStatus.Editing) }
    }

    fun submit() {
        val candidate = uiState.value.url.trim().trimEnd('/')
        val message = validate(candidate)
        if (message != null) {
            uiState.update { it.copy(status = ServerSetupStatus.Invalid(message)) }
            return
        }
        viewModelScope.launch {
            uiState.update { it.copy(status = ServerSetupStatus.Saving) }

            // **繋ぎ先だけ変えない。** セッションもライブラリキャッシュも
            // 変更前のサーバのもので、残すと別サーバのトークンで叩く状態になる
            // （docs/adr/0030）。値が変わったときだけ落とす。
            val previous = settingsRepository.observeSettings().first().serverBaseUrl
            if (previous.isNotBlank() && previous != candidate) {
                logOut()
            }

            settingsRepository.updateServerBaseUrl(candidate)
            // 疎通確認はログインで行う。ここで叩ける未認証のエンドポイントが無いため。
            uiState.update { it.copy(url = candidate, status = ServerSetupStatus.Configured) }
        }
    }

    private fun validate(value: String): String? = when {
        value.isBlank() -> "URL を入力してください。"
        !value.startsWith("http://") && !value.startsWith("https://") ->
            "http:// または https:// で始まる URL を入力してください。"
        value.length <= "https://".length -> "ホスト名が入力されていません。"
        else -> null
    }
}
