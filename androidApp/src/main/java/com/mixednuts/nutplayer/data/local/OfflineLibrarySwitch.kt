package com.mixednuts.nutplayer.data.local

import android.content.ContentResolver
import com.mixednuts.nutplayer.data.preference.SettingsDataStore
import com.mixednuts.nutplayer.data.repository.LibraryRepositoryImpl
import com.mixednuts.nutplayer.domain.library.LibrarySource
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.local.LocalLibraryRepository
import com.mixednuts.nutplayer.local.LocalLibraryScanner
import com.mixednuts.nutplayer.local.SwitchableLibraryRepository
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * 出所ごとの [LibraryRepository] を差し替える（docs/adr/0076 決定5・7）。
 *
 * **Windows の `LibrarySourceSwitch` に当たるもの。** あちらは
 * `AudioSourceFactory` と `PlaylistRepository` も束ねているが、
 * Android は**再生が Media3、プレイリストが Room** で部品の構成が違うので、
 * ここで入れ替えるのは**ライブラリだけ**。
 *
 * | | オンライン | オフライン |
 * |---|---|---|
 * | ライブラリ | [LibraryRepositoryImpl]（Room） | [LocalLibraryRepository]（メモリ + 索引） |
 * | 再生 | `MediaItemFactory` が URL を入れる | 同じ工場が `content://` を入れる（決定6） |
 * | プレイリスト | Room | **Room のまま**（宿題。混ざらないかは未確認） |
 *
 * ## 入れ物を分ける（docs/adr/0070 決定2）
 *
 * **オフラインの曲を Room へ入れない**（決定5）。
 * Room の `nutplayer.db` はオンラインの同期結果を持っているので、
 * 同じ表へ入れれば**同じ曲が2行並ぶ。**
 *
 * ## [Provider] で受ける理由
 *
 * [LibraryRepositoryImpl] は Room の DAO と通信層を抱えるので、
 * **オフラインしか使わない人のために組み立てたくない。**
 * 実際に選ばれたときだけ作る。
 */
@Singleton
class OfflineLibrarySwitch @Inject constructor(
    private val online: Provider<LibraryRepositoryImpl>,
    private val resolver: ContentResolver,
    private val index: AndroidScanIndexStore,
    private val settings: SettingsDataStore,
) {
    /**
     * 画面と使いどころが握るもの。**中身だけが入れ替わる。**
     *
     * 初期値はオンライン。起動直後に [applySource] が呼ばれて確定する。
     */
    val library: SwitchableLibraryRepository by lazy {
        SwitchableLibraryRepository(online.get())
    }

    /**
     * 出所を反映する。**呼ぶ前に再生を止めること**（docs/adr/0070 決定5）。
     *
     * 根が未設定のオフラインは**空のライブラリ**にする。
     * 適当な場所を既定にすると「鳴らない理由が分からない」状態になる。
     */
    fun applySource(source: LibrarySource) {
        library.replaceWith(repositoryFor(source))
    }

    private fun repositoryFor(source: LibrarySource): LibraryRepository = when (source) {
        LibrarySource.Online -> online.get()
        is LibrarySource.Offline -> offlineFor(source)
    }

    private fun offlineFor(source: LibrarySource.Offline): LibraryRepository =
        LocalLibraryRepository(
            // SAF で歩く（docs/adr/0076 決定1・3）。**パスでは歩けない。**
            walker = DocumentTreeWalker(
                resolver = resolver,
                treeUriString = source.root,
                audioExtensions = LocalLibraryScanner.DEFAULT_EXTENSIONS,
            ),
            // 索引のキーは tree URI。**根が変われば索引も別物**（docs/adr/0070 決定9）。
            indexKey = source.root,
            index = index,
        )

    /** いま選ばれている出所。**画面の分岐にも使う**（決定6・7）。 */
    suspend fun currentSource(): LibrarySource? = settings.readLibrarySource()
}
