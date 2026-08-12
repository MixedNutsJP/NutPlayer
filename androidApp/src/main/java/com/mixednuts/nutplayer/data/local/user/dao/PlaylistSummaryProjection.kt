package com.mixednuts.nutplayer.data.local.user.dao

/** 一覧用の射影。曲の実体を引かないためのもの（docs/03 §4）。 */
data class PlaylistSummaryProjection(
    val id: Long,
    val name: String,
    val trackCount: Int,
)
