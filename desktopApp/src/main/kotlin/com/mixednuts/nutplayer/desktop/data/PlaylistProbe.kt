package com.mixednuts.nutplayer.desktop.data

import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.m3u.M3uCharset
import com.mixednuts.nutplayer.domain.m3u.M3uParser
import com.mixednuts.nutplayer.domain.m3u.M3uWriter
import com.mixednuts.nutplayer.domain.model.AlbumFilter
import com.mixednuts.nutplayer.domain.playlist.TrackMatcher
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ExportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ImportPlaylistUseCase
import com.mixednuts.nutplayer.remote.authenticator.SessionLostNotifier
import com.mixednuts.nutplayer.remote.mapper.TrackDomainMapper
import com.mixednuts.nutplayer.repository.ServerLibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.io.path.deleteIfExists

/**
 * プレイリストの作成・書き出し・取り込みを通しで確かめる（docs/adr/0055）。
 *
 * ```
 * ./gradlew :desktopApp:probePlaylist
 * ```
 *
 * **音は鳴らない。** 見たいのは M3U の往復で、特に
 * **Android 版と同じ照合が働くか**。書き出したものを読み直して、
 * 全曲が段1（`#NUTPLAYER:id`）で解決できれば往復が成立している。
 *
 * 画面を合成クリックで叩かない代わりに、**画面と同じ経路**（use case）を通す
 * （docs/adr/0040 決定8）。
 */
object PlaylistProbe {

    @JvmStatic
    fun main(args: Array<String>) {
        runBlocking { probe() }
    }

    private suspend fun probe() {
        val settings = DesktopSettingsStore()
        val sessionStore = DesktopSessionStore()

        if (settings.readServerBaseUrl().isBlank() || !sessionStore.hasSession()) {
            error("先に probeServer でログインしておくこと")
        }

        val network = DesktopNetwork(
            serverUrls = settings,
            sessionStore = sessionStore,
            onSessionLost = object : SessionLostNotifier {
                override fun notifySessionLost() = println("  !! セッションが失われた")
            },
        )

        val library: LibraryRepository = ServerLibraryRepository(
            api = network.api,
            mapper = TrackDomainMapper(),
            errorMapper = network.errorMapper,
        )

        println("--- 同期 ---")
        when (val result = library.sync()) {
            is AppResult.Failure -> error("同期に失敗した: ${result.error}")
            is AppResult.Success -> println("  ${result.value.updatedCount} 件")
        }

        /*
         * **本物の置き場を汚さない。** 検証のたびに手元のプレイリストが
         * 増えるのは困る（このアプリでは消したら戻らない。docs/adr/0015）。
         */
        val files = TemporaryFiles()
        val playlists: PlaylistRepository = DesktopPlaylistRepository(
            store = PlaylistStore(files),
            tracks = library.observeAllTracks(),
        )
        val documents = DesktopDocumentGateway()

        val album = library.observeAlbums(AlbumFilter.All).first().firstOrNull()
            ?: error("アルバムが1件も無い")
        val tracks = library.observeTracks(album.id).first()
        println("--- 素材 ---")
        println("  ${album.title} / ${tracks.size} 曲")

        // ---- 作る ----
        val id = playlists.create("probe")
        playlists.addTracks(id, tracks)
        val created = playlists.observePlaylist(id).first() ?: error("作れていない")
        println("--- 作成 ---")
        println("  ${created.name} / ${created.trackCount} 曲 / 解決できない ${created.missingCount} 曲")

        // ---- 書き出す ----
        val target = Files.createTempFile("nutplayer-probe", ".m3u8")
        val export = ExportPlaylistUseCase(
            gateway = documents,
            charset = M3uCharset(),
            writer = M3uWriter(),
            repository = playlists,
            streamUrls = DesktopStreamUrlResolver { settings.settings.value.serverBaseUrl },
        )
        when (val result = export(id, DocumentRef(target.toString()))) {
            is AppResult.Failure -> error("書き出せない: ${result.error}")
            is AppResult.Success -> Unit
        }
        val text = Files.readString(target)
        println("--- 書き出し ---")
        println("  $target")
        println("  ${text.lines().size} 行 / ${Files.size(target)} バイト")
        text.lines().take(3).forEach { println("  | $it") }

        // ---- 読み直す ----
        val import = ImportPlaylistUseCase(
            gateway = documents,
            charset = M3uCharset(),
            parser = M3uParser(),
            matcher = TrackMatcher(),
            libraryRepository = library,
            playlistRepository = playlists,
        )
        when (val result = import(DocumentRef(target.toString()))) {
            is AppResult.Failure -> error("取り込めない: ${result.error}")
            is AppResult.Success -> {
                val report = result.value
                println("--- 取り込み ---")
                println("  「${report.playlistName}」")
                println("  解決 ${report.addedCount} 曲 / 未解決 ${report.missingCount} 曲")

                // **どの段で当たったかを見る。** 段1 以外が混ざるなら、
                // 自分が書いた M3U を自分で読めていない（docs/08 §4）。
                report.resolved.groupingBy { it.source }.eachCount().forEach { (source, count) ->
                    println("  ${source::class.simpleName}: $count 曲")
                }
                report.unresolved.take(5).forEach { println("  !! 未解決: ${it.label}") }

                if (report.missingCount == 0 && report.addedCount == tracks.size) {
                    println("OK: 往復した")
                } else {
                    println("!! 往復していない（${tracks.size} 曲 → ${report.addedCount} 曲）")
                }
            }
        }

        target.deleteIfExists()
    }

    /** 検証中だけの置き場。**`%LOCALAPPDATA%` を触らない。** */
    private class TemporaryFiles : FileStore {
        private val contents = mutableMapOf<String, String>()

        override fun read(fileName: String): String? = contents[fileName]

        override fun write(fileName: String, content: String) {
            contents[fileName] = content
        }

        override fun delete(fileName: String) {
            contents.remove(fileName)
        }
    }
}
