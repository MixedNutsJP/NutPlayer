package com.mixednuts.nutplayer.playback

import android.net.Uri
import android.provider.DocumentsContract
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * オフラインの曲の在りかを引く（docs/adr/0076 決定6）。
 *
 * **オンラインなら null を返す。** [MediaItemFactory] はそれを見て
 * サーバの URL へ落ちる。
 *
 * ## 相対パスから組み立てる
 *
 * 走査のときに `content://` は分かっているが、[Track] はそれを持たない
 * （`relativePath` だけを持つ）。索引に URI を足す案もあったが、
 * **`shared` の `ScannedTrack` に Android の事情を入れることになる**ので取らなかった。
 *
 * 代わりに **tree URI と相対パスから組み直す。**
 *
 * ```
 * tree:      content://com.android.externalstorage.documents/tree/primary%3AMusic
 * 文書 id:   primary:Music          ← getTreeDocumentId
 * 相対パス:  ラブライブ/μ's/…/001-Love marginal.flac
 * 組み直し:  primary:Music/ラブライブ/μ's/…/001-Love marginal.flac
 * ```
 *
 * ### **これは文書 id がパス状であることに頼っている**
 *
 * 端末のストレージ（`ExternalStorageProvider`）は `<ボリューム>:<相対パス>` の形で、
 * SD カードや USB でも同じ。**音源のフォルダとして現実的な相手はこれ。**
 *
 * クラウド系の提供者（Drive など）は不透明な id を使うので**組み直せない。**
 * その場合は開けずに鳴らない。**黙って鳴らないのが一番悪い**ので、
 * 開けなかったことは Media3 の失敗として画面に出る。
 * 実際に困る報告が出たら、索引に URI を持たせる形へ変える（宿題）。
 */
@Singleton
class LocalTrackUris @Inject constructor(
    private val settings: SettingsDataStore,
) {
    private val _offlineRoot = MutableStateFlow<String?>(null)

    /** いまのオフラインの根（tree URI）。オンラインなら null。 */
    val offlineRoot: StateFlow<String?> = _offlineRoot.asStateFlow()

    /**
     * 出所を反映する。**`MediaItemFactory` は同期で引くので、ここで先に畳む。**
     *
     * 曲ごとに `DataStore` を読むと、1,943 曲の投入で同じ回数読むことになる
     * （`StreamQualityResolver` が音質を1回だけ解決するのと同じ理由。docs/adr/0025 決定5）。
     */
    suspend fun refresh() {
        _offlineRoot.value = (settings.readLibrarySource() as? LibrarySource.Offline)
            ?.root
            ?.let { root -> root.takeIf { it.isNotBlank() } }
    }

    /** 手元の在りか。**オンライン、または組み直せなければ null。** */
    fun uriOf(track: Track): String? {
        val root = _offlineRoot.value ?: return null

        /*
         * **`relativePath` はサーバ版では欠けうる**（契約上は任意）。
         * オフラインの走査は必ず入れるので、無いのは「オンラインの曲が
         * 混ざった」ときだけ。その場合は組み直さない。
         */
        val relativePath = track.relativePath?.takeIf { it.isNotBlank() } ?: return null

        return runCatching {
            val tree = Uri.parse(root)
            val rootDocumentId = DocumentsContract.getTreeDocumentId(tree)
            DocumentsContract
                .buildDocumentUriUsingTree(tree, "$rootDocumentId/$relativePath")
                .toString()
        }.getOrNull()
    }
}
