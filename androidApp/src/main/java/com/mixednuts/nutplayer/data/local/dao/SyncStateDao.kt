package com.mixednuts.nutplayer.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.mixednuts.nutplayer.data.local.entity.SyncStateEntity

@Dao
interface SyncStateDao {

    /**
     * カーソル。**行が無ければ null**、つまり全件同期になる。
     * キャッシュが作り直された直後は必ずここに落ちる（[SyncStateEntity] の KDoc）。
     */
    @Query("SELECT last_synced_at FROM sync_state WHERE id = :id")
    suspend fun readCursor(id: Int = SyncStateEntity.SINGLETON_ID): String?

    @Upsert
    suspend fun upsert(state: SyncStateEntity)

    suspend fun writeCursor(value: String) {
        upsert(SyncStateEntity(lastSyncedAt = value))
    }

    @Query("DELETE FROM sync_state")
    suspend fun clear()
}
