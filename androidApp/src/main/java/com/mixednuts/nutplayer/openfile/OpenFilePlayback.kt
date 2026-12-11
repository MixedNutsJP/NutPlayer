package com.mixednuts.nutplayer.openfile

/**
 * 外から開かれた1曲を鳴らす口（docs/adr/0079 決定2・11）。
 *
 * **`RootViewModel` はこれだけを見る。**
 * 実体（[OpenFilePlayer]）は `ContentResolver` と `PlaybackController` と
 * 抱え手を持つので、**試験では組み立てられない。**
 *
 * 口を切ったのは [com.mixednuts.nutplayer.domain.library.LibrarySourceGateway] と同じ理由
 * （docs/adr/0076 の「試験が組めないのは設計の報せだった」）。
 */
interface OpenFilePlayback {

    /** 開いて鳴らす。**キューを差し替える**（決定2）。 */
    suspend fun open(uriString: String)

    /**
     * いま単発を抱えているか（決定11）。
     *
     * **起動の振り分けが見る。** 抱えているなら出所を聞かずに再生画面へ送る。
     */
    fun hasOpened(): Boolean
}
