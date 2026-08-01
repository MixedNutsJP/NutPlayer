package com.mixednuts.nutplayer.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 差分同期のカーソル。**キャッシュ DB の中に置く**（docs/05-data-model.md §8）。
 *
 * **DataStore に置いてはいけない。** 実機で次の壊れ方をした。
 *
 * 1. スキーマ変更で `fallbackToDestructiveMigration()` が `tracks` を空にする
 * 2. カーソルは DataStore に残っているので、次の同期が `since=<前回値>` で走る
 * 3. **差分の33曲しか返らず、ライブラリが 2,035 曲から 33 曲に減った**
 *
 * カーソルは「どこまでキャッシュに取り込んだか」を表す値なので、
 * **キャッシュと同じ寿命でなければ意味を持たない。** 同じ DB に置けば、
 * キャッシュが消えるときに必ず一緒に消える。この不変条件を構造で担保する。
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    /** 1行しか持たない。常に [SINGLETON_ID]。 */
    @PrimaryKey @ColumnInfo(name = "id") val id: Int = SINGLETON_ID,
    /** サーバが返した `server_time`。端末時計は使わない。 */
    @ColumnInfo(name = "last_synced_at") val lastSyncedAt: String?,
) {
    companion object {
        const val SINGLETON_ID: Int = 0
    }
}
