package com.mixednuts.nutplayer.desktop.ui.playlist

import com.mixednuts.nutplayer.desktop.ui.AppErrorText
import com.mixednuts.nutplayer.domain.file.DocumentRef
import com.mixednuts.nutplayer.domain.model.Playlist
import com.mixednuts.nutplayer.domain.model.PlaylistId
import com.mixednuts.nutplayer.domain.model.PlaylistSummary
import com.mixednuts.nutplayer.domain.model.Track
import com.mixednuts.nutplayer.domain.playlist.ImportReport
import com.mixednuts.nutplayer.domain.repository.PlaylistRepository
import com.mixednuts.nutplayer.domain.result.AppResult
import com.mixednuts.nutplayer.domain.usecase.ExportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.ImportPlaylistUseCase
import com.mixednuts.nutplayer.domain.usecase.PlayPlaylistUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * プレイリストの画面の状態（docs/adr/0055）。
 *
 * **`ViewModel` と名乗らない**（他の presenter と同じ理由）。
 *
 * 選択中のプレイリストを自分で持ち、一覧と詳細を1つの presenter で賄う。
 * 分けると「一覧で消したのに詳細が残る」の同期を手で書くことになる。
 */
class PlaylistPresenter(
    private val repository: PlaylistRepository,
    private val importPlaylist: ImportPlaylistUseCase,
    private val exportPlaylist: ExportPlaylistUseCase,
    private val playPlaylist: PlayPlaylistUseCase,
    private val scope: CoroutineScope,
) {
    private val _selected = MutableStateFlow<PlaylistId?>(null)
    val selected: StateFlow<PlaylistId?> = _selected.asStateFlow()

    /** 取り込みや書き出しの結果。**次の操作まで消さない。** */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    val playlists: StateFlow<List<PlaylistSummary>> = repository.observePlaylists()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val current: StateFlow<Playlist?> = _selected
        .flatMapLatest { id ->
            if (id == null) MutableStateFlow(null) else repository.observePlaylist(id)
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    fun select(id: PlaylistId?) {
        _selected.value = id
        _notice.value = null
    }

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            // **作った直後に開く。** 作ってから探させない。
            _selected.value = repository.create(trimmed)
        }
    }

    fun rename(id: PlaylistId, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        scope.launch { repository.rename(id, trimmed) }
    }

    fun delete(id: PlaylistId) {
        scope.launch {
            repository.delete(id)
            // 消したものを開いたままにしない。
            if (_selected.value == id) _selected.value = null
        }
    }

    fun removeEntry(id: PlaylistId, position: Int) {
        scope.launch { repository.removeEntry(id, position) }
    }

    /**
     * 一覧から曲を入れる（docs/adr/0055 の追記）。
     *
     * **結果を必ず出す。** プレイリストの面を開いていないところから入れるので、
     * 何も言わないと入ったのかどうか分からない。
     */
    fun addTracks(id: PlaylistId, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        scope.launch {
            repository.addTracks(id, tracks)
            val name = repository.observePlaylist(id).first()?.name.orEmpty()
            _notice.value = "「$name」に ${tracks.size} 曲を追加しました"
        }
    }

    /** 新しいプレイリストを作って入れる。名前が重なれば `(2)` が付く。 */
    fun addToNew(name: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        scope.launch {
            val id = repository.create(name.trim().ifEmpty { "新しいプレイリスト" })
            repository.addTracks(id, tracks)
            val created = repository.observePlaylist(id).first()?.name.orEmpty()
            _notice.value = "「$created」を作って ${tracks.size} 曲を追加しました"
        }
    }

    fun move(id: PlaylistId, from: Int, to: Int) {
        scope.launch { repository.move(id, from, to) }
    }

    fun play(id: PlaylistId, startAt: Int) {
        scope.launch { playPlaylist(id, startAtPosition = startAt) }
    }

    /** まるごとシャッフル（docs/adr/0058）。Android 版と同じ導線。 */
    fun playShuffled(id: PlaylistId) {
        scope.launch { playPlaylist(id, shuffled = true) }
    }

    /**
     * M3U を読み込む。**未解決の行を黙って捨てない**（docs/08 §6）。
     *
     * Android と同じユースケースを通すので、**照合の規則も同じ**。
     * つまり Android 版が書き出した M3U はそのまま読める。
     */
    fun import(path: String) {
        scope.launch {
            _notice.value = when (val result = importPlaylist(DocumentRef(path))) {
                is AppResult.Success -> {
                    _selected.value = idOf(result.value.playlistName)
                    describe(result.value)
                }

                is AppResult.Failure -> "取り込めませんでした: ${AppErrorText.of(result.error)}"
            }
        }
    }

    /** M3U に書き出す。**これが唯一の退避手段**（docs/adr/0015）。 */
    fun export(id: PlaylistId, path: String) {
        scope.launch {
            _notice.value = when (val result = exportPlaylist(id, DocumentRef(path))) {
                is AppResult.Success -> "書き出し完了: $path"
                is AppResult.Failure -> "書き出し失敗: ${AppErrorText.of(result.error)}"
            }
        }
    }

    /** 保存ダイアログに出す既定のファイル名。 */
    suspend fun suggestedFileName(id: PlaylistId): String = exportPlaylist.suggestedFileNameOf(id)

    private fun idOf(name: String): PlaylistId? =
        playlists.value.firstOrNull { it.name == name }?.id

    /**
     * 取り込み結果の文言。
     *
     * **解決できなかった数を必ず出す。** 「取り込みました」だけだと、
     * 半分しか入っていなくても成功に見える。
     */
    private fun describe(report: ImportReport): String {
        val resolved = report.resolved.size
        val unresolved = report.unresolved.size
        return if (unresolved == 0) {
            "「${report.playlistName}」に $resolved 曲を取り込みました"
        } else {
            "「${report.playlistName}」に $resolved 曲を取り込みました" +
                "（$unresolved 楽曲はライブラリにありません）"
        }
    }
}
