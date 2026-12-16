package com.mixednuts.nutplayer.desktop.ui.settings

import com.mixednuts.nutplayer.desktop.log.LogDetail
import com.mixednuts.nutplayer.domain.library.LibrarySource

/**
 * 設定の面に出す値（docs/adr/0046・0056）。
 *
 * **秘匿値は載せない。** トークンは有無すら出す用が無いので持たない
 * （docs/03-detailed-design.md §3.6 と同じ扱い）。
 */
data class SettingsUiState(
    /**
     * いま見ている出所（docs/adr/0070 決定5）。
     *
     * **null は「まだ選んでいない」。** 設定の面が出る時点では選ばれているが、
     * 型としては同じものを使う（別の表し方を増やさない）。
     */
    val librarySource: LibrarySource?,
    /** 保存済みの音源の置き場。**空なら未設定。** */
    val offlineRoot: String,
    /** いま保存されている接続先。**打ち込み中の値ではない。** */
    val serverBaseUrl: String,
    /** 入力欄の中身。[serverBaseUrl] と違っていてよい（「保存」を押すまで効かない）。 */
    val serverUrlDraft: String,
    val serverUrlStatus: ServerUrlStatus,
    val syncStatus: LibrarySyncStatus,
    val cacheLimitBytes: Long,
    /** いま置き場が占めている大きさ。数え直すまでは古い値のまま。 */
    val cacheUsedBytes: Long,
    /** 数え直している最中か。ディスクを舐めるので一瞬ではない。 */
    val isMeasuring: Boolean,
    /** 記録をどこまで出すか（docs/adr/0082 決定5）。 */
    val logDetail: LogDetail,
) {
    /** 打ち込んだ値が保存済みと違うか。「保存」を出し分ける根拠。 */
    val hasServerUrlEdit: Boolean get() = serverUrlDraft.trim().trimEnd('/') != serverBaseUrl

    companion object {
        fun initial(
            serverBaseUrl: String,
            cacheLimitBytes: Long,
            librarySource: LibrarySource?,
            offlineRoot: String,
            logDetail: LogDetail,
        ): SettingsUiState = SettingsUiState(
            logDetail = logDetail,
            librarySource = librarySource,
            offlineRoot = offlineRoot,
            serverBaseUrl = serverBaseUrl,
            serverUrlDraft = serverBaseUrl,
            serverUrlStatus = ServerUrlStatus.Editing,
            syncStatus = LibrarySyncStatus.Idle,
            cacheLimitBytes = cacheLimitBytes,
            cacheUsedBytes = 0L,
            isMeasuring = true,
        )
    }
}

/**
 * 接続先の入力欄がいまどうなっているか（docs/adr/0056）。
 *
 * **「エラー文字列が null かどうか」で表さない。** 断られた理由と、
 * 切り替えの最中と、打ち込んでいるだけの状態は別物（docs/06 §1.5）。
 */
sealed interface ServerUrlStatus {

    /** 打ち込んでいる最中。まだ何も起きていない。 */
    data object Editing : ServerUrlStatus

    /** 形が URL になっていない。[reason] はそのまま画面へ出す。 */
    data class Rejected(val reason: String) : ServerUrlStatus

    /** 保存を押したが、いまの接続先と同じだった。**落とさない。** */
    data object Unchanged : ServerUrlStatus

    /** 切り替えている最中。ログアウトを待っている。 */
    data object Switching : ServerUrlStatus
}

/**
 * ライブラリの取り込みがいまどうなっているか（docs/adr/0061）。
 *
 * **「終わった」を黙らない。** 何も出さないと「押したが何も起きない」と区別が付かない
 * （決定2）。件数が変わらなければ「増えていない」ことが分かる。
 */
sealed interface LibrarySyncStatus {

    /** まだ押していない。 */
    data object Idle : LibrarySyncStatus

    /** 取り込んでいる最中。押している間は押せなくする（決定4）。 */
    data object Running : LibrarySyncStatus

    /** 終わった。[trackCount] は取り込んだ後の総数。 */
    data class Done(val trackCount: Int) : LibrarySyncStatus

    /** 失敗した。[reason] はそのまま画面へ出す。 */
    data class Failed(val reason: String) : LibrarySyncStatus
}
