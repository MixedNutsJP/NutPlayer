package com.mixednuts.nutplayer.ui.screen.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.domain.auth.Credentials
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.LogInUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 送信状態。「送信中かつ失敗」のような存在しない組み合わせを作らないため sealed。 */
sealed interface LoginStatus {
    data object Idle : LoginStatus
    data object Submitting : LoginStatus
    data class Failed(val error: AppError) : LoginStatus
    data object Succeeded : LoginStatus
}

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val status: LoginStatus = LoginStatus.Idle,
) {
    val canSubmit: Boolean
        get() = username.isNotBlank() && password.isNotEmpty() && status !is LoginStatus.Submitting
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val logIn: LogInUseCase,
) : ViewModel() {

    private val uiState = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = uiState.asStateFlow()

    fun onUsernameChange(value: String) {
        uiState.update { it.copy(username = value, status = it.status.cleared()) }
    }

    fun onPasswordChange(value: String) {
        uiState.update { it.copy(password = value, status = it.status.cleared()) }
    }

    fun submit() {
        val current = uiState.value
        if (!current.canSubmit) return
        viewModelScope.launch {
            uiState.update { it.copy(status = LoginStatus.Submitting) }
            // Credentials は toString を潰してあるので、ログに載っても平文は出ない。
            val credentials = Credentials(current.username.trim(), current.password)
            val status = when (val result = logIn(credentials)) {
                is AppResult.Success -> LoginStatus.Succeeded
                is AppResult.Failure -> LoginStatus.Failed(result.error)
            }
            uiState.update { it.copy(status = status) }
        }
    }

    /** 入力を変えたらエラー表示を消す。 */
    private fun LoginStatus.cleared(): LoginStatus =
        if (this is LoginStatus.Failed) LoginStatus.Idle else this
}
