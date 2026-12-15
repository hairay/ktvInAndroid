package com.hairay.ktv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** settings 表的資料存取：key-value 的 get/put（歌庫資料夾 URI、預設音量、Key 偏移、線上模式開關等）。 */
@Dao
interface SettingsDao {

    /** `key` 為 SQLite 關鍵字，查詢需以反引號跳脫。 */
    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Query("SELECT * FROM settings")
    suspend fun getAll(): List<Setting>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(setting: Setting)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun remove(key: String)
}
