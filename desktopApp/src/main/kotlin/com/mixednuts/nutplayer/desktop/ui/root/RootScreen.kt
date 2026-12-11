package com.mixednuts.nutplayer.desktop.ui.root

import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mixednuts.nutplayer.desktop.AppComponent
import com.mixednuts.nutplayer.desktop.update.UpdatePresenter
import com.mixednuts.nutplayer.desktop.ui.library.LibraryScreen
import com.mixednuts.nutplayer.desktop.ui.login.LoginScreen

/**
 * 出す画面を選ぶ（docs/adr/0042）。
 *
 * ここが `NavHost` の代わり。**画面が2つしかない**ので、ナビゲーションの仕組みを
 * 入れるより `when` 1つの方が読める。増えたら考える。
 */
@Composable
fun RootScreen(component: AppComponent, updatePresenter: UpdatePresenter) {
    val state by component.rootPresenter.uiState.collectAsState()

    when (val current = state) {
        RootUiState.Starting -> Splash("起動しています…")
        RootUiState.Restoring -> Splash("前回のセッションを確かめています…")
        RootUiState.Syncing -> Splash("ライブラリを取り込んでいます…")

        // 出所を選んでもらう（docs/adr/0070 決定5）。**既定でどちらにも寄せない。**
        is RootUiState.ChoosingSource -> SourceChooserScreen(
            error = current.error,
            savedOfflineRoot = component.savedOfflineRoot,
            onChoose = component.rootPresenter::chooseSource,
        )

        /*
         * 外から開かれた1曲だけを鳴らしている（docs/adr/0080 決定2）。
         *
         * **出所もログインも通っていない状態で出る。**
         * ライブラリに依らない画面なので、ここに置ける。
         */
        is RootUiState.PlayingOneOff -> OneOffScreen(
            openFiles = component.openFiles,
            controller = component.controller,
            volumeControl = component.volumeControl,
            outputControl = component.outputControl,
            onVolumeSettled = component::rememberVolume,
            onSelectOutput = component::selectOutput,
            onLeave = component.rootPresenter::leaveOneOff,
        )

        is RootUiState.SignedOut -> LoginScreen(
            presenter = component.loginPresenter,
            initialServerUrl = component.savedServerUrl,
            restoreError = current.error,
        )

        is RootUiState.Ready -> LibraryScreen(
            presenter = component.libraryPresenter,
            settingsPresenter = component.settingsPresenter,
            updatePresenter = updatePresenter,
            playlistPresenter = component.playlistPresenter,
            effectPresenter = component.effectPresenter,
            controller = component.controller,
            volumeControl = component.volumeControl,
            outputControl = component.outputControl,
            onVolumeSettled = component::rememberVolume,
            onEffectsSettled = component::rememberEffects,
            onSelectOutput = component::selectOutput,
            covers = component.covers,
            savedQueuePane = component.savedQueuePane,
            onQueuePaneSettled = component::rememberQueuePane,
            syncNotice = current.syncError?.let { "同期に失敗しました: ${AppErrorText.of(it)}" },
            playbackNotice = component.playbackNotice,
            openFileNotice = component.openFileNotice,
            onDismissOpenFileNotice = component.openFiles::dismissNotice,
        )
    }
}

@Composable
private fun Splash(message: String) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator()
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
