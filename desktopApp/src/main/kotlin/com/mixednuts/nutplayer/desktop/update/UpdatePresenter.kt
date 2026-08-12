package com.mixednuts.nutplayer.desktop.update

import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import com.mixednuts.nutplayer.domain.model.AppVersion
import com.mixednuts.nutplayer.domain.repository.AppUpdateRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 更新の確認と適用（docs/adr/0054）。
 *
 * **`ViewModel` と名乗らない**（他の presenter と同じ理由）。
 *
 * 落とすのも入れるのも画面のスレッドでやらない。
 */
class UpdatePresenter(
    private val repository: AppUpdateRepository,
    private val download: InstallerDownload,
    private val launcher: InstallerLauncher,
    private val scope: CoroutineScope,
    private val installed: AppVersion? = InstalledVersion.current,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** いま動いている版。表示に使う。読めなければ null。 */
    val installedVersionName: String? get() = installed?.name

    /**
     * サーバに聞く。
     *
     * **未公開でも失敗にしない**（docs/adr/0031）。サーバが Windows 版に
     * まだ対応していない間もここを通るので、赤字を出さない。
     */
    fun check() {
        if (_state.value is UpdateState.Checking) return
        if (installed == null) {
            _state.value = UpdateState.VersionUnknown
            return
        }

        _state.value = UpdateState.Checking
        scope.launch {
            _state.value = when (val result = repository.fetchLatest()) {
                is AppResult.Success -> UpdateDecision.of(installed, result.value)
                is AppResult.Failure -> UpdateState.Failed("更新を確認できません: ${AppErrorText.of(result.error)}")
            }
        }
    }

    /** 落とす。照合まで通ったら [UpdateState.Ready] になる。 */
    fun downloadUpdate() {
        val release = (_state.value as? UpdateState.Available)?.release ?: return

        _state.value = UpdateState.Downloading(release, progress = null)
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                download.fetch(release) { progress ->
                    _state.value = UpdateState.Downloading(release, progress)
                }
            }
            _state.value = if (file == null) {
                // **照合に落ちたことを黙らない。** 壊れたものを実行させない根拠。
                UpdateState.Failed("DL失敗または不明なファイル")
            } else {
                // 溜め込まない。入れる直前に古い落とし物を片付ける。
                withContext(Dispatchers.IO) { download.forgetOthers(keep = file) }
                UpdateState.Ready(release, file)
            }
        }
    }

    /**
     * 入れる。**成功するとアプリが終わる**（インストーラが開き直す）。
     *
     * 起こせなければ終わらせない。終わらせてしまうと、
     * 更新もできないまま画面だけ消えることになる。
     */
    fun installAndRestart() {
        val ready = _state.value as? UpdateState.Ready ?: return
        if (!launcher.install(ready.installer)) {
            _state.value = UpdateState.Failed("インストーラーを起動できませんでした")
        }
    }
}
