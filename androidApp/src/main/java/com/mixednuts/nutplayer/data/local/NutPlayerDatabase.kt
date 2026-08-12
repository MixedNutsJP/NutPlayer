package com.mixednuts.nutplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mixednuts.nutplayer.data.local.dao.SyncStateDao
import com.mixednuts.nutplayer.data.local.dao.TrackDao
import com.mixednuts.nutplayer.data.local.entity.SyncStateEntity
import com.mixednuts.nutplayer.data.local.entity.TrackEntity

/**
 * ライブラリのローカルキャッシュ。
 *
 * 中身は失っても `/api/v1/sync` で再取得できるため、**破壊的マイグレーションを許容する**
 * （docs/05-data-model.md §8）。「捨てられること」がこの DB の性質であり、
 * だからこそスキーマを気軽に変えられる。
 *
 * **ユーザーデータ（プレイリスト）はここに置かない。** 復元できないため、
 * `UserDatabase` に分けてある（docs/adr/0016）。
 *
 * version 2: `rel_path` 列と索引を追加（docs/adr/0018）。
 * version 3: 差分同期のカーソルを `sync_state` として**この DB に取り込んだ**。
 * DataStore に置いたままだと、破棄されたキャッシュに対して差分同期が走り、
 * ライブラリが 2,035 曲から 33 曲に減る（[SyncStateEntity] の KDoc）。
 */
@Database(
    entities = [TrackEntity::class, SyncStateEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class NutPlayerDatabase : RoomDatabase() {

    abstract fun trackDao(): TrackDao

    abstract fun syncStateDao(): SyncStateDao

    companion object {
        const val NAME: String = "nutplayer.db"
    }
}
