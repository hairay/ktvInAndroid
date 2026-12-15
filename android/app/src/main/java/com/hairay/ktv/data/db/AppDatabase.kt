package com.hairay.ktv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/** Room 資料庫：song、queue_item、play_history、settings 四表（規格書 §7）。 */
@Database(
    entities = [Song::class, QueueItem::class, PlayHistory::class, Setting::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun queueDao(): QueueDao
    abstract fun playHistoryDao(): PlayHistoryDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        const val DATABASE_NAME = "ktv.db"
    }
}
