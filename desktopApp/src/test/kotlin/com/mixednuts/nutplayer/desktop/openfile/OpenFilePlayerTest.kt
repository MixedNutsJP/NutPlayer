package com.mixednuts.nutplayer.desktop.openfile

import com.mixednuts.nutplayer.domain.audio.AudioSource
import com.mixednuts.nutplayer.domain.audio.AudioSourceFactory
import com.mixednuts.nutplayer.domain.model.AlbumId
import com.mixednuts.nutplayer.domain.model.ArtistName
import com.mixednuts.nutplayer.domain.model.AudioCodec
import com.mixednuts.nutplayer.domain.model.AudioQuality
import com.mixednuts.nutplayer.domain.model.PlaybackQueue
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.model.TrackId
import com.mixednuts.nutplayer.domain.playback.PlaybackController
import com.mixednuts.nutplayer.domain.playback.PlaybackMode
import com.mixednuts.nutplayer.domain.playback.PlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * 外から開かれた1曲の扱い（docs/adr/0079 決定1・2・4・9）。
 *
 * **音は鳴らさない。** [OpenFilePlayer] が [PlaybackController] に何を頼むか、
 * 被せた工場が誰に回すかだけを見る。
 *
 * ## なぜ試験を足したか
 *
 * 通し動作（実際にアプリを起動して1曲開く）では
 * **[OpenFilePlayer.wrap] の順序違いが露見しない。**
 * 単発しか鳴らしていないので、「ライブラリの曲を次へ回す」側が壊れていても通る。
 * 壊れると**ライブラリの再生が全部黙って鳴らなくなる**ので、ここで縛る。
 */
class OpenFilePlayerTest {

    /** 頼まれたことだけを覚える。再生はしない。 */
    private class FakeController : PlaybackController {

        val queues = mutableListOf<List<Track>>()

        private val playCount = MutableStateFlow(0)

        val played: Int get() = playCount.value

        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState.Idle)

        override val queue: StateFlow<PlaybackQueue> = MutableStateFlow(PlaybackQueue.Empty)

        override val mode: StateFlow<PlaybackMode> = MutableStateFlow(PlaybackMode.SEQUENTIAL)

        override suspend fun setQueue(tracks: List<Track>, startIndex: Int) {
            queues.add(tracks)
        }

        override fun play() {
            playCount.value += 1
        }

        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun skipTo(index: Int) = Unit
        override fun setMode(mode: PlaybackMode) = Unit
        override suspend fun stopAndClear() = Unit
    }

    /** ライブラリ側の工場。**問われたかを覚える。** */
    private class RecordingFactory(private val answer: AudioSource? = null) : AudioSourceFactory {

        val asked = mutableListOf<TrackId>()

        override fun open(track: Track): AudioSource? {
            asked.add(track.id)
            return answer
        }
    }

    /**
     * **単発を開く手を偽物にする。**
     *
     * 実物（`MiniAudioFileSource`）は静的初期化で `nutaudio.dll` を要求するので、
     * 差し替えないと [OpenFilePlayer.wrap] の分岐に入った時点で
     * `ExceptionInInitializerError` になる。
     */
    private fun playerWith(
        controller: FakeController,
        openOneOff: (Path) -> AudioSource? = { SilentSource() },
    ) = OpenFilePlayer(controller = { controller }, openOneOff = openOneOff)

    /**
     * 空のファイルを1つ置く。
     *
     * **中身は要らない。** タグは読めずに `TrackTags.empty` へ落ちるが、
     * 形式は拡張子から決まる（`AudioCodec.fromExtension`）ので、
     * 見たい分岐はすべて踏める。
     */
    private fun file(name: String): Path {
        val directory = Files.createTempDirectory("oneoff")
        return Files.write(directory.resolve(name), ByteArray(0))
    }

    private fun libraryTrack(id: Long) = Track(
        id = TrackId(id),
        title = "ライブラリの曲",
        artist = "だれか",
        albumId = AlbumId("album"),
        albumTitle = "アルバム",
        albumArtist = ArtistName("だれか"),
        series = "シリーズ",
        relativePath = "シリーズ/アルバム/01.flac",
        discNumber = 1,
        trackNumber = 1,
        durationSeconds = 100.0,
        quality = AudioQuality(
            codec = AudioCodec.FLAC,
            sampleRateHz = 44100,
            bitDepth = 16,
            channels = 2,
            bitrateKbps = null,
        ),
        hasArtwork = false,
    )

    // ---- キューの差し替え（決定2） ----

    @Test
    fun `キューを差し替えて鳴らし始める`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)

        player.open(file("x.flac"))

        assertEquals("差し替えは1度だけ", 1, controller.queues.size)
        assertEquals("単発の1曲だけになる", 1, controller.queues.single().size)
        assertEquals(1, controller.played)
        assertNull("断っていないのに理由が出ている", player.notice.value)
    }

    @Test
    fun `抱えた単発を公開する`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)
        val path = file("x.flac")

        player.open(path)

        assertEquals(path.toAbsolutePath().toString(), player.current.value?.location)
    }

    /** **相対パスを持たせない**（決定4）。入れると根の下だと思って解決されて失敗する。 */
    @Test
    fun `単発は相対パスを持たない`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)

        player.open(file("x.flac"))

        assertNull(player.current.value?.track?.relativePath)
    }

    /** 次に開かれたら**置き換わる**（決定1）。溜め込まない。 */
    @Test
    fun `次に開かれたら置き換わる`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)

        player.open(file("first.flac"))
        val first = player.current.value?.track?.id
        player.open(file("second.flac"))

        assertEquals(2, controller.queues.size)
        assertNotEquals(first, player.current.value?.track?.id)
    }

    // ---- 被せた工場の順序（決定4。ここが本命） ----

    @Test
    fun `単発は絶対パスで開き、ライブラリ側へ回さない`() = runBlocking {
        val controller = FakeController()
        val opened = mutableListOf<Path>()
        val player = playerWith(controller, openOneOff = { opened.add(it); SilentSource() })
        val next = RecordingFactory()
        val wrapped = player.wrap(next)

        val path = file("x.flac")
        player.open(path)
        val source = wrapped.open(player.current.value!!.track)

        assertEquals("ライブラリ側へ回してしまった", emptyList<TrackId>(), next.asked)
        assertEquals("絶対パスで開いていない", listOf(path.toAbsolutePath()), opened)
        assertTrue("音源を返していない", source is SilentSource)
    }

    /**
     * **単発でない曲は次へ回す。**
     *
     * これが通らないと、被せた工場がライブラリの再生を全部壊す。
     */
    @Test
    fun `ライブラリの曲は単発を抱えていても次へ回す`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)
        val next = RecordingFactory()
        val wrapped = player.wrap(next)

        player.open(file("x.flac"))
        val track = libraryTrack(id = 12345)
        wrapped.open(track)

        assertEquals(listOf(track.id), next.asked)
    }

    @Test
    fun `単発が無ければ素通しする`() {
        val next = RecordingFactory()
        val track = libraryTrack(id = 777)

        playerWith(FakeController()).wrap(next).open(track)

        assertEquals(listOf(track.id), next.asked)
    }

    @Test
    fun `次が返した音源をそのまま返す`() {
        val source = SilentSource()
        val next = RecordingFactory(answer = source)

        val returned = playerWith(FakeController()).wrap(next).open(libraryTrack(id = 1))

        assertSame(source, returned)
    }

    // ---- 断り方（決定9） ----

    /** 黙って何も起きないのが一番悪い。**理由を出してキューは触らない。** */
    @Test
    fun `鳴らせない形式は断る`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)

        player.open(file("x.m4a"))

        assertEquals("キューを触ってしまった", 0, controller.queues.size)
        assertNull("抱えてしまった", player.current.value)
        assertTrue(
            "理由が出ていない: ${player.notice.value}",
            player.notice.value?.contains("非対応") == true,
        )
    }

    @Test
    fun `ファイルが無ければ断る`() = runBlocking {
        val controller = FakeController()
        val player = playerWith(controller)

        player.open(Path.of("D:/no/such/directory/file.flac"))

        assertEquals(0, controller.queues.size)
        assertTrue(
            "理由が出ていない: ${player.notice.value}",
            player.notice.value?.contains("見つかりません") == true,
        )
    }

    @Test
    fun `知らせは押せば消える`() = runBlocking {
        val player = playerWith(FakeController())

        player.open(file("x.m4a"))
        player.dismissNotice()

        assertNull(player.notice.value)
    }

    /** 何も鳴らさない [AudioSource]。素通しの確認にだけ使う。 */
    private class SilentSource : AudioSource {
        override val sampleRateHz: Int = 44100
        override val channelCount: Int = 2
        override val totalFrames: Long = 0
        override fun read(samples: FloatArray, frameCount: Int): Int = 0
        override fun seekToFrame(frame: Long): Boolean = false
        override fun close() = Unit
    }
}
