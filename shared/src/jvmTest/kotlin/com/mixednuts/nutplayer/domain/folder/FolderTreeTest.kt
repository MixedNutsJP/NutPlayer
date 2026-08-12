package com.mixednuts.nutplayer.domain.folder

import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `rel_path` から木を組む（docs/adr/0018）。
 *
 * **実測した構造をそのまま検証項目にする。**
 * 深さ1〜4が混在し、同じ階層にフォルダと曲が並ぶ。
 */
class FolderTreeTest {

    private fun track(id: Long, path: String?) = Track(
        id = TrackId(id),
        title = path?.substringAfterLast('/')?.substringBeforeLast('.') ?: "曲$id",
        artist = "実演者",
        albumId = AlbumId("album"),
        albumTitle = "アルバム",
        albumArtist = ArtistName("アーティスト"),
        series = path?.substringBefore('/') ?: "",
        relativePath = path,
        discNumber = 1,
        trackNumber = id.toInt(),
        durationSeconds = 200.0,
        quality = AudioQuality(AudioCodec.FLAC, 44_100, 16, 2, 1_000),
        hasArtwork = true,
    )

    /** 実測の代表形。深さ1〜4を含む。 */
    private val tree = FolderTree(
        listOf(
            track(1, "Pile/チェックメイト.flac"),
            track(2, "Pile/ドリームトリガー.flac"),
            track(3, "capsule/FLASH BEST/レトロメモリー.flac"),
            track(4, "けいおん/放課後ティータイム/Disc 1/カレーのちライス.flac"),
            track(5, "ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!/ときめき分類学.flac"),
            track(6, "ラブライブ/μ's/僕らは今のなかで.flac"),
        ),
    )

    @Test
    fun `ルートには第1階層のフォルダが並ぶ`() {
        val names = tree.childrenOf("").map { it.name }

        // ASCII が先、日本語が後。既存のアーティスト一覧（COLLATE NOCASE）と同じ並び。
        assertEquals(listOf("capsule", "Pile", "けいおん", "ラブライブ"), names)
    }

    @Test
    fun `深さ1 フォルダ直下の曲が出る`() {
        // 実測で 173 曲がこの形。フォルダを挟まずシリーズ直下にある。
        val children = tree.childrenOf("Pile")

        assertEquals(2, children.size)
        assertTrue(children.all { it is FolderNode.Song })
        assertEquals(listOf("チェックメイト.flac", "ドリームトリガー.flac"), children.map { it.name })
    }

    @Test
    fun `深さ4 まで潜れる`() {
        assertEquals(listOf("Aqours", "μ's"), tree.childrenOf("ラブライブ").map { it.name })
        assertEquals(listOf("AZALEA"), tree.childrenOf("ラブライブ/Aqours").map { it.name })
        assertEquals(
            listOf("トリコリコPLEASE!!"),
            tree.childrenOf("ラブライブ/Aqours/AZALEA").map { it.name },
        )
        assertEquals(
            listOf("ときめき分類学.flac"),
            tree.childrenOf("ラブライブ/Aqours/AZALEA/トリコリコPLEASE!!").map { it.name },
        )
    }

    @Test
    fun `同じ階層でフォルダが先、曲が後に並ぶ`() {
        // 実測で混在するのは4シリーズ。並びが安定しないと押し間違える。
        val mixed = FolderTree(
            listOf(
                track(1, "S/曲.flac"),
                track(2, "S/アルバム/中の曲.flac"),
            ),
        )

        val children = mixed.childrenOf("S")

        assertTrue("フォルダが先に来ていない", children.first() is FolderNode.Directory)
        assertTrue("曲が後に来ていない", children.last() is FolderNode.Song)
    }

    @Test
    fun `フォルダの曲数は孫以下も数える`() {
        val loveLive = tree.childrenOf("").filterIsInstance<FolderNode.Directory>()
            .single { it.name == "ラブライブ" }

        // Aqours/AZALEA/… の1曲 と μ's の1曲。
        assertEquals(2, loveLive.trackCount)
    }

    @Test
    fun `フォルダ配下の全曲を取れる`() {
        assertEquals(setOf(5L, 6L), tree.tracksUnder("ラブライブ").map { it.id.value }.toSet())
        assertEquals(setOf(5L), tree.tracksUnder("ラブライブ/Aqours").map { it.id.value }.toSet())
        assertEquals(6, tree.tracksUnder("").size)
    }

    @Test
    fun `rel_path が無い曲は木に載らない`() {
        // サーバが未対応の版。落ちずに空になること。
        val noPath = FolderTree(listOf(track(1, null), track(2, null)))

        assertTrue(noPath.isEmpty)
        assertTrue(noPath.childrenOf("").isEmpty())
    }

    @Test
    fun `空のライブラリでも落ちない`() {
        val empty = FolderTree(emptyList())

        assertTrue(empty.isEmpty)
        assertTrue(empty.tracksUnder("").isEmpty())
    }

    @Test
    fun `知らないパスは空を返す`() {
        assertTrue(tree.childrenOf("存在しない").isEmpty())
        assertTrue(tree.tracksUnder("存在しない").isEmpty())
    }

    @Test
    fun `記号や日本語を含むパスが壊れない`() {
        // μ's のアポストロフィ、!! や ～ を含むフォルダ名。
        val symbols = FolderTree(
            listOf(
                track(1, "ラブライブ/μ's/曲.flac"),
                track(2, "S/SET LIST ～グレイテストソングス～/曲.flac"),
                track(3, "S/トリコリコPLEASE!!/曲.flac"),
            ),
        )

        assertEquals(listOf("μ's"), symbols.childrenOf("ラブライブ").map { it.name })
        assertEquals(
            listOf("SET LIST ～グレイテストソングス～", "トリコリコPLEASE!!"),
            symbols.childrenOf("S").map { it.name },
        )
    }

    @Test
    fun `同名フォルダが別の親にあっても混ざらない`() {
        val duplicated = FolderTree(
            listOf(
                track(1, "A/Disc 1/曲a.flac"),
                track(2, "B/Disc 1/曲b.flac"),
            ),
        )

        assertEquals(listOf("曲a.flac"), duplicated.childrenOf("A/Disc 1").map { it.name })
        assertEquals(listOf("曲b.flac"), duplicated.childrenOf("B/Disc 1").map { it.name })
    }
}
