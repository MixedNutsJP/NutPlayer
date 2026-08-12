package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.m3u.M3uCharset
import com.mixednuts.nutplayer.domain.m3u.M3uParser
import com.mixednuts.nutplayer.domain.m3u.NutPlayerHint
import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.playlist.ImportReport
import com.mixednuts.nutplayer.domain.playlist.TrackMatcher
import com.mixednuts.nutplayer.domain.playlist.UnresolvedEntry
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.result.map
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * M3U を読み込んでプレイリストを作る。
 *
 * **未解決の行を黙って捨てない。** 結果を [ImportReport] で返し、画面が曲名付きで出す
 * （docs/08-playlist-and-m3u.md §6）。
 *
 * **同名は上書きせず `(2)` を付ける。** 名前の重複解決は Repository が担う。
 */
class ImportPlaylistUseCase @Inject constructor(
    private val gateway: DocumentGateway,
    private val charset: M3uCharset,
    private val parser: M3uParser,
    private val matcher: TrackMatcher,
    private val libraryRepository: LibraryRepository,
    private val playlistRepository: PlaylistRepository,
) {
    suspend operator fun invoke(source: DocumentRef): AppResult<ImportReport> =
        gateway.read(source).map { bytes ->
            val document = parser.parse(charset.decode(bytes))
            val index = matcher.index(libraryRepository.observeAllTracks().first())

            // 解決できた行とできなかった行に分ける。順序は M3U のまま保つ。
            val outcomes = document.entries.map { entry ->
                val hint = entry.hint as? NutPlayerHint.Known
                entry to index.resolve(
                    uri = entry.uri,
                    trackId = hint?.trackId,
                    albumId = hint?.albumId,
                    titleHint = entry.displayName,
                )
            }

            val resolved = outcomes.mapNotNull { (_, match) -> match }

            // 1曲も解決できなくても空のプレイリストは作る。
            // 名前と件数が残るので、ライブラリを直してから読み直す手掛かりになる。
            val id = playlistRepository.create(nameOf(source))
            playlistRepository.addTracks(id, resolved.map { it.track })

            ImportReport(
                // **作成後に実際の名前を読み直す。**
                // 同名があれば Repository が `(2)` を付けるので、要求した名前と食い違う。
                // 実機で「Favorites を取り込みました」と出しながら
                // 一覧には「Favorites (2)」が並ぶ状態になっていた。
                playlistName = playlistRepository.observePlaylist(id).first()?.name
                    ?: nameOf(source),
                resolved = resolved,
                unresolved = outcomes
                    .filter { (_, match) -> match == null }
                    .map { (entry, _) -> UnresolvedEntry(entry.uri, entry.displayName) },
            )
        }

    /**
     * プレイリスト名はファイル名から作る。
     *
     * FiiO の `<name>.playlist.m3u8` のような二重拡張子も落とす。
     * 取れなければ既定名にする（**インポート自体は失敗させない**）。
     */
    private suspend fun nameOf(source: DocumentRef): String {
        val displayName = gateway.displayNameOf(source) ?: return DEFAULT_NAME
        return displayName
            .removeSuffix(".m3u8")
            .removeSuffix(".m3u")
            .removeSuffix(".playlist")
            .trim()
            .ifEmpty { DEFAULT_NAME }
    }

    private companion object {
        const val DEFAULT_NAME = "読み込んだプレイリスト"
    }
}
