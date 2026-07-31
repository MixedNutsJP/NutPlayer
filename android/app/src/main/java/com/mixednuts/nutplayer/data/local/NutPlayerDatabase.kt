package com.mixednuts.nutplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mixednuts.nutplayer.data.local.dao.TrackDao
import com.mixednuts.nutplayer.data.local.entity.TrackEntity

/**
 * ライブラリのローカルキャッシュ。
 *
 * 中身は失っても `/api/v1/sync` で再取得できるため、v1 の間は破壊的マイグレーションを
 * 許容する（docs/05-data-model.md §8）。
 */
@Database(
    entities = [TrackEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class NutPlayerDatabase : RoomDatabase() {

    abstract fun trackDao(): TrackDao

    companion object {
        const val NAME: String = "nutplayer.db"
    }
}
