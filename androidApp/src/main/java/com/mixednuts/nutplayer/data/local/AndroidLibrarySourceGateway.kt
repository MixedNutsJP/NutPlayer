package com.mixednuts.nutplayer.data.local

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.library.LibrarySourceGateway
import com.mixednuts.nutplayer.playback.LocalTrackUris
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 出所の読み書きと反映（docs/adr/0076 決定1・5・6・7）。
 *
 * **`android.net.Uri` をこのクラスの外へ出さない**（docs/06 §2.4）。
 */
@Singleton
class AndroidLibrarySourceGateway @Inject constructor(
    private val settings: SettingsDataStore,
    private val librarySwitch: OfflineLibrarySwitch,
    private val localTrackUris: LocalTrackUris,
    private val resolver: ContentResolver,
) : LibrarySourceGateway {

    override fun observe(): Flow<LibrarySource?> = settings.observeLibrarySource()

    override suspend fun read(): LibrarySource? = settings.readLibrarySource()

    override suspend fun choose(source: LibrarySource) {
        /*
         * **許可を先に取る。** 保存だけ済んで許可が無いと、
         * 次回起動で「選んだのに読めない」状態になる。
         */
        if (source is LibrarySource.Offline && source.isConfigured) {
            persistAccess(source.root)
        }
        settings.setLibrarySource(source)
        apply(source)
    }

    override suspend fun apply(source: LibrarySource) {
        librarySwitch.applySource(source)
        // 再生の宛先も揃える（決定6）。**曲ごとに設定を読まないため先に畳む。**
        localTrackUris.refresh()
    }

    /**
     * 選んだフォルダを次回も読めるようにする（決定1）。
     *
     * **失敗しても止めない。** 許可が取れなければ走査が空になるだけで、
     * そのとき画面に出る。ここで落とすと何も選べなくなる。
     */
    private fun persistAccess(treeUri: String) {
        runCatching {
            resolver.takePersistableUriPermission(
                Uri.parse(treeUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
}
