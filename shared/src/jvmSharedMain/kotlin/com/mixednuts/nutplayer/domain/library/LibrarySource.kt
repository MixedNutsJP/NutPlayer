package com.mixednuts.nutplayer.domain.library

/**
 * ライブラリの出所（docs/adr/0070 決定1）。
 *
 * **混在モードは無い。** アプリは常にどちらか一方だけを見る。
 * 排他にしてあるので「重複の判定」「どちらを優先するか」「片方が消えたら」
 * という問題がそもそも発生しない。
 *
 * 画面に出す語は **「オンライン」「オフライン」** の2つ
 * （docs/adr/0070 決定5。スラッシュで繋がない）。
 *
 * ルートを文字列で持つのは、**保存するのがこの形**だから。
 * `Path` は `shared` でも使えるが、未設定を空文字で表せる方が
 * 保存と復元の経路が1本で済む（接続先 URL と同じ扱い。docs/adr/0022）。
 */
sealed interface LibrarySource {

    /** 画面と設定に出す名前。 */
    val label: String

    /** サーバに繋ぐ。これまでどおり。 */
    data object Online : LibrarySource {
        override val label: String get() = "オンライン"
    }

    /**
     * 手元のフォルダを見る。
     *
     * [root] が空なら**まだ選んでいない。** 空のまま歩かせない
     * （適当な場所を既定にすると「鳴らない理由が分からない」状態を作る。
     * `LocalFileAudioSourceFactory` と同じ考え方）。
     */
    data class Offline(val root: String) : LibrarySource {
        override val label: String get() = "オフライン"

        val isConfigured: Boolean get() = root.isNotBlank()
    }
}
