package com.mixednuts.nutplayer.domain.usecase

import com.mixednuts.nutplayer.data.fake.FakeLibraryRepository
import com.mixednuts.nutplayer.data.fake.FakePlaylistRepository
import com.mixednuts.nutplayer.data.fake.SampleLibrary
import com.mixednuts.nutplayer.data.m3u.M3uCharset
import com.mixednuts.nutplayer.data.m3u.M3uParser
import com.mixednuts.nutplayer.domain.file.DocumentGateway
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.playlist.MatchSource
import com.mixednuts.nutplayer.domain.playlist.TrackMatcher
import com.mixednuts.nutplayer.domain.result.AppResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SAF をフェイクにして、インポートの規則を端末なしで固定する。
 *
 * `DocumentGateway` を domain のインターフェースにしてあるのでこれができる
 * （docs/06 §2.4。`android.net.Uri` を持ち込むと `src/test` で `Stub!` になる）。
 */
private class FakeDocumentGateway(
    private val content: String,
    private val displayName: String?,
) : DocumentGateway {
    val written = mutableListOf<ByteArray>()

    override suspend fun read(ref: DocumentRef): AppResult<ByteArray> =
        AppResult.Success(M3uCharset().encode(content))

    override suspend fun write(ref: DocumentRef, bytes: ByteArray): AppResult<Unit> {
        written += bytes
        return AppResult.Success(Unit)
    }

    override suspend fun displayNameOf(ref: DocumentRef): String? = displayName
}

class ImportPlaylistUseCaseTest {

    private val library = FakeLibraryRepository()
    private val playlists = FakePlaylistRepository()

    private fun importerOf(content: String, displayName: String? = "お気に入り.m3u8") =
        ImportPlaylistUseCase(
            gateway = FakeDocumentGateway(content, displayName),
            charset = M3uCharset(),
            parser = M3uParser(),
            matcher = TrackMatcher(),
            libraryRepository = library,
            playlistRepository = playlists,
        )

    private val head = SampleLibrary.tracks.first()

    @Test
    fun `id と曲名が一致すれば取り込む`() = runTest {
        val content = """
            #EXTM3U
            #EXTINF:240,${head.artist} - ${head.title}
            #NUTPLAYER:id=${head.id.value},album_id=${head.albumId.value}
            ${head.relativePath}
        """.trimIndent()

        val result = importerOf(content)(DocumentRef("dummy"))

        val report = (result as AppResult.Success).value
        assertEquals(1, report.addedCount)
        assertEquals(0, report.missingCount)
        assertEquals(head.id, report.tracks.single().id)
        assertEquals(MatchSource.TrackId, report.resolved.single().source)
    }

    @Test
    fun `プレイリストが作られて曲が入る`() = runTest {
        val content = "#EXTM3U\n#NUTPLAYER:id=${head.id.value}\n${head.relativePath}"

        importerOf(content)(DocumentRef("dummy"))

        val summaries = playlists.observePlaylists().first()
        assertEquals(1, summaries.size)
        assertEquals("お気に入り", summaries.single().name)
        assertEquals(1, summaries.single().trackCount)
    }

    @Test
    fun `拡張子を落として名前にする`() = runTest {
        // FiiO の `<name>.playlist.m3u8` のような二重拡張子も落とす。
        val importer = importerOf("#EXTM3U", displayName = "通勤用.playlist.m3u8")

        importer(DocumentRef("dummy"))

        assertEquals("通勤用", playlists.observePlaylists().first().single().name)
    }

    @Test
    fun `表示名が取れなければ既定名にする`() = runTest {
        // インポート自体は失敗させない。
        importerOf("#EXTM3U", displayName = null)(DocumentRef("dummy"))

        assertEquals(
            "読み込んだプレイリスト",
            playlists.observePlaylists().first().single().name,
        )
    }

    @Test
    fun `未解決の行を報告に残す`() = runTest {
        // 黙って捨てない。見えていれば人間が判断できる（docs/08 §6）。
        val content = """
            #EXTM3U
            #NUTPLAYER:id=${head.id.value}
            ${head.relativePath}
            #EXTINF:100,存在しないアーティスト - 存在しない曲
            どこにも/無い/曲.flac
        """.trimIndent()

        val report = (importerOf(content)(DocumentRef("dummy")) as AppResult.Success).value

        assertEquals(1, report.addedCount)
        assertEquals(1, report.missingCount)
        assertEquals(2, report.totalCount)
        assertEquals("存在しないアーティスト - 存在しない曲", report.unresolved.single().label)
    }

    @Test
    fun `1曲も解決できなくてもプレイリストは作る`() = runTest {
        // 名前と件数が残るので、ライブラリを直してから読み直す手掛かりになる。
        val content = "#EXTM3U\n知らない/曲.flac"

        val report = (importerOf(content)(DocumentRef("dummy")) as AppResult.Success).value

        assertEquals(0, report.addedCount)
        assertEquals(1, report.missingCount)
        assertEquals(1, playlists.observePlaylists().first().size)
    }

    @Test
    fun `同名なら括弧2を付けて別に作る`() = runTest {
        // 上書きは取り返しがつかない（docs/adr/0015）。
        playlists.create("お気に入り")

        val report = (importerOf("#EXTM3U")(DocumentRef("dummy")) as AppResult.Success).value

        assertEquals(
            listOf("お気に入り", "お気に入り (2)"),
            playlists.observePlaylists().first().map { it.name },
        )
        // **報告にも実際の名前を出す。** 要求した名前をそのまま返すと、
        // 「お気に入り を取り込みました」と出しながら一覧には「お気に入り (2)」が並ぶ
        // （実機で踏んだ）。
        assertEquals("お気に入り (2)", report.playlistName)
    }

    @Test
    fun `M3U の順序が保たれる`() = runTest {
        val tracks = SampleLibrary.tracks.take(3).reversed()
        val content = buildString {
            appendLine("#EXTM3U")
            tracks.forEach { track ->
                appendLine("#NUTPLAYER:id=${track.id.value}")
                appendLine(track.relativePath)
            }
        }

        val report = (importerOf(content)(DocumentRef("dummy")) as AppResult.Success).value

        assertEquals(tracks.map { it.id }, report.tracks.map { it.id })
    }

    @Test
    fun `Shift_JIS の M3U も読める`() = runTest {
        // 古い .m3u が日本語環境で Shift_JIS のことがある（docs/08 §3）。
        val sjisContent = "#EXTM3U\n#NUTPLAYER:id=${head.id.value}\n${head.relativePath}"
        val gateway = object : DocumentGateway {
            override suspend fun read(ref: DocumentRef) = AppResult.Success(
                sjisContent.toByteArray(charset("Shift_JIS")),
            )
            override suspend fun write(ref: DocumentRef, bytes: ByteArray) =
                AppResult.Success(Unit)
            override suspend fun displayNameOf(ref: DocumentRef): String = "旧.m3u"
        }
        val importer = ImportPlaylistUseCase(
            gateway, M3uCharset(), M3uParser(), TrackMatcher(), library, playlists,
        )

        val report = (importer(DocumentRef("dummy")) as AppResult.Success).value

        assertTrue("Shift_JIS が読めていない", report.addedCount == 1)
    }
}
