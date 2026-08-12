package com.mixednuts.nutplayer.domain.folder

import com.mixednuts.nutplayer.domain.model.Track

/**
 * フォルダツリーの1項目（docs/adr/0018）。
 *
 * **同じ階層にフォルダと曲が混在する。** 実測で深さ1 に 173 曲あり、
 * `Pile/チェックメイト.flac` のようにシリーズ直下へ置かれている。
 * sealed にしてあるので、描き分けの漏れを `when` が指摘する。
 */
sealed interface FolderNode {

    val name: String

    data class Directory(
        override val name: String,
        /** ルートからの絶対パス。`ラブライブ/Aqours` の形。 */
        val path: String,
        /** 配下（孫以下を含む）の曲数。 */
        val trackCount: Int,
    ) : FolderNode

    data class Song(
        override val name: String,
        val track: Track,
    ) : FolderNode
}
