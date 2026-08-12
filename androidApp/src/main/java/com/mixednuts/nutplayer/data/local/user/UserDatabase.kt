package com.mixednuts.nutplayer.data.local.user

import androidx.room.Database
import androidx.room.RoomDatabase
import com.mixednuts.nutplayer.data.local.user.dao.PlaylistDao
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntity
import com.mixednuts.nutplayer.data.local.user.entity.PlaylistEntryEntity

/**
 * ユーザーが作ったデータ。**キャッシュとは別ファイルにする**（docs/adr/0016）。
 *
 * `NutPlayerDatabase` は `/api/v1/sync` で必ず再構築できるので
 * `fallbackToDestructiveMigration()` で気軽に捨てられる。
 * **こちらはサーバに複製が無く、一度消えたら復元できない。**
 * 同居させると、次にキャッシュのスキーマを変えた瞬間にプレイリストが消える。
 *
 * したがって**破壊的移行を使わず、`Migration` を明示的に書く**。
 * version を上げるときは、移行前後でプレイリストが保たれることを確認してから出す。
 */
@Database(
    entities = [PlaylistEntity::class, PlaylistEntryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class UserDatabase : RoomDatabase() {

    abstract fun playlistDao(): PlaylistDao

    companion object {
        const val NAME: String = "nutplayer_user.db"
    }
}
