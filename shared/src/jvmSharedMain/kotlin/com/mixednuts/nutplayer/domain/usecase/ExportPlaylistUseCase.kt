package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.domain.m3u.M3uCharset
import com.mixednuts.nutplayer.domain.m3u.M3uWriter
import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.StreamQuality
import com.mixednuts.nutplayer.domain.playback.StreamUrlResolver
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.result.AppError
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * プレイリストを M3U に書き出す。
 *
 * **これが唯一の退避手段**になる（docs/adr/0015）。
 * サーバに複製が無いため、端末を初期化するとプレイリストは消える。
 */
class ExportPlaylistUseCase @Inject constructor(
    private val gateway: DocumentGateway,
    private val charset: M3uCharset,
    private val writer: M3uWriter,
    private val repository: PlaylistRepository,
    private val streamUrls: StreamUrlResolver,
) {
    suspend operator fun invoke(id: PlaylistId, target: DocumentRef): AppResult<Unit> {
        val playlist = repository.observePlaylist(id).first()
            ?: return AppResult.Failure(AppError.NotFound("playlist ${id.value}"))

        // rel_path の無い曲だけがこの URL を使う。全曲ぶん先に解決しておく。
        // write() は suspend でないので、その場では取りに行けない。
        //
        // **常に原音で書き出す**（docs/adr/0025 決定6）。他のプレーヤーへ渡すファイルに、
        // 書き出した瞬間の回線状態を焼き込む理由が無い。
        val urls = playlist.playableTracks
            .associate { it.id to streamUrls.stream(it.id, StreamQuality.ORIGIN) }

        val text = writer.write(playlist) { track -> urls[track.id].orEmpty() }
        return gateway.write(target, charset.encode(text))
    }

    /** 保存ダイアログの既定ファイル名。 */
    suspend fun suggestedFileNameOf(id: PlaylistId): String {
        val name = repository.observePlaylist(id).first()?.name ?: "playlist"
        // SAF は名前を丸めてくれるが、区切り文字だけは自分で落とす。
        return "${name.replace('/', '_').replace('\\', '_')}$EXTENSION"
    }

    private companion object {
        /**
         * `.m3u8` にする。UTF-8 であることを拡張子で示す慣習で、
         * FiiO の「M3U プレイリストのインポート」もこれを見る（docs/08 §3）。
         */
        const val EXTENSION = ".m3u8"
    }
}
