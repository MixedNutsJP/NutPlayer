package com.mixednuts.nutplayer.desktop.image

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.repository.LibraryRepository
import com.mixednuts.nutplayer.domain.tag.TagReader
import com.mixednuts.nutplayer.local.PathAudioFileRef
import com.mixednuts.nutplayer.tag.FlacTagReader
import com.mixednuts.nutplayer.tag.Mp3TagReader
import com.mixednuts.nutplayer.tag.WavTagReader
import kotlinx.coroutines.flow.first
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension

/**
 * 手元の音源からジャケットを取る（docs/adr/0070 決定8）。
 *
 * ```
 * 1. 曲に埋め込まれた絵（FLAC の PICTURE / ID3 の APIC）
 * 2. 無ければ同じフォルダの cover.jpg / folder.jpg …
 * ```
 *
 * **サーバ版（`/api/v1/cover/{album_id}`）と役割は同じで、出どころだけが違う。**
 *
 * ## アルバムの代表を1曲選ぶ
 *
 * ジャケットはアルバム単位で求められるが、絵は曲に付いている。
 * **絵を持っている曲を優先して選ぶ。** 先頭の曲だけを見ると、
 * 1曲目にだけ絵が無いアルバムで「無い」と答えてしまう。
 */
class LocalCoverSource(
    private val root: Path,
    private val library: LibraryRepository,
    private val readers: List<TagReader> = listOf(FlacTagReader(), Mp3TagReader(), WavTagReader()),
) {
    private val readerByExtension: Map<String, TagReader> =
        readers.flatMap { reader -> reader.extensions.map { it to reader } }.toMap()

    /** 絵のバイト列。無ければ null。**復号は呼び出し側**（skiko を `shared` へ持ち込まない）。 */
    suspend fun load(albumId: AlbumId): ByteArray? {
        val tracks = library.observeTracks(albumId).first()
        if (tracks.isEmpty()) return null

        // **絵を持っている曲を先に見る。** 1曲目に絵が無いアルバムがある。
        val candidates = tracks.sortedByDescending { it.hasArtwork }

        candidates.asSequence()
            .mapNotNull { it.relativePath }
            .mapNotNull { embeddedIn(root.resolve(it)) }
            .firstOrNull()
            ?.let { return it }

        // 埋め込みが無い。同じフォルダに置かれた画像を探す。
        return candidates.asSequence()
            .mapNotNull { it.relativePath }
            .map { root.resolve(it).parent }
            .distinct()
            .mapNotNull(::folderImageIn)
            .firstOrNull()
    }

    private fun embeddedIn(path: Path): ByteArray? {
        val reader = readerByExtension[path.extension.lowercase()] ?: return null
        return runCatching { reader.read(PathAudioFileRef(path))?.picture?.bytes }
            .getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * フォルダに置かれた画像。
     *
     * **名前は決め打ちで探す。** フォルダ内の画像を全部見て一番大きいものを選ぶ、
     * といった推測はしない。意図しない絵（メンバー写真・歌詞カード）を拾う。
     */
    private fun folderImageIn(directory: Path?): ByteArray? {
        if (directory == null) return null
        return FOLDER_IMAGE_NAMES.asSequence()
            .map(directory::resolve)
            .firstOrNull { Files.isRegularFile(it) }
            ?.let { runCatching { Files.readAllBytes(it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
    }

    private companion object {

        /**
         * 探す名前。**よく使われる順**に並べる。
         *
         * 大文字小文字は Windows では区別されないので、小文字だけで足りる。
         */
        val FOLDER_IMAGE_NAMES = listOf(
            "cover.jpg", "cover.jpeg", "cover.png",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.png",
            "album.jpg", "album.png",
        )
    }
}
