package com.mixednuts.nutplayer.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mixednuts.nutplayer.BuildConfig
import com.mixednuts.nutplayer.data.update.ApkDownloader
import com.mixednuts.nutplayer.data.update.ApkInstaller
import com.mixednuts.nutplayer.domain.model.AppRelease
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** アプリ更新の進行（docs/adr/0031）。 */
sealed interface UpdateStatus {
    /** まだ調べていない。 */
    data object Idle : UpdateStatus

    data object Checking : UpdateStatus

    /** 調べた結果、入っている版が最新だった。 */
    data object UpToDate : UpdateStatus

    data class Available(val release: AppRelease) : UpdateStatus

    /** [progress] は 0.0〜1.0。負値なら長さ不明。 */
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateStatus

    /** 落とし終えたが「不明なアプリのインストール」が未許可。 */
    data class NeedsPermission(val release: AppRelease, val apk: File) : UpdateStatus

    /** インストール画面へ渡せる状態。 */
    data class ReadyToInstall(val release: AppRelease, val apk: File) : UpdateStatus

    data class Failed(val error: AppError) : UpdateStatus
}

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val repository: AppUpdateRepository,
    private val downloader: ApkDownloader,
    private val installer: ApkInstaller,
) : ViewModel() {

    private val updateState = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val state: StateFlow<UpdateStatus> = updateState.asStateFlow()

    val installedVersionName: String = BuildConfig.VERSION_NAME

    /**
     * 起動のたびには調べない。**利用者が設定を開いたときだけ**問い合わせる。
     *
     * 自動で調べると、更新を出さない版でも毎回1リクエスト増える。
     * 頻度に見合う価値が無い。
     */
    fun check() {
        if (updateState.value is UpdateStatus.Checking) return
        updateState.value = UpdateStatus.Checking
        viewModelScope.launch {
            updateState.value = when (val result = repository.fetchLatest()) {
                is AppResult.Success -> {
                    val release = result.value
                    // 比較は versionCode のみ。versionName は表示専用。
                    if (release != null && release.isNewerThan(BuildConfig.VERSION_CODE)) {
                        UpdateStatus.Available(release)
                    } else {
                        UpdateStatus.UpToDate
                    }
                }
                is AppResult.Failure -> UpdateStatus.Failed(result.error)
            }
        }
    }

    fun download(release: AppRelease) {
        updateState.value = UpdateStatus.Downloading(release, 0f)
        viewModelScope.launch {
            val result = downloader.download(release) { progress ->
                updateState.value = UpdateStatus.Downloading(release, progress)
            }
            updateState.value = when (result) {
                is AppResult.Success -> readyOrPermission(release, result.value)
                is AppResult.Failure -> UpdateStatus.Failed(result.error)
            }
        }
    }

    /**
     * 許可を与えて戻ってきたときに呼ぶ。
     *
     * **許可画面から戻る経路に結果は返らない**（設定アプリなので）。
     * 画面が再開したときに自分で見直す。
     */
    fun recheckPermission() {
        val current = updateState.value
        if (current is UpdateStatus.NeedsPermission) {
            updateState.value = readyOrPermission(current.release, current.apk)
        }
    }

    fun permissionSettingsIntent() = installer.permissionSettingsIntent()

    fun installIntent(apk: File) = installer.installIntent(apk)

    /** ダイアログを閉じたときに呼ぶ。次に開いたら調べ直す。 */
    fun dismiss() {
        updateState.value = UpdateStatus.Idle
    }

    private fun readyOrPermission(release: AppRelease, apk: File): UpdateStatus =
        if (installer.canInstall()) {
            UpdateStatus.ReadyToInstall(release, apk)
        } else {
            UpdateStatus.NeedsPermission(release, apk)
        }
}
