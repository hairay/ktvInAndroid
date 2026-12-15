package com.hairay.ktv.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** 播放歷史含對應歌曲。 */
data class PlayHistoryWithSong(
    @Embedded val entry: PlayHistory,
    @Relation(parentColumn = "songId", entityColumn = "id")
    val song: Song,
)

/** play_history 表的資料存取：插入與最近 N 筆（FR-11 最近點播）。 */
@Dao
interface PlayHistoryDao {

    @Insert
    suspend fun insert(entry: PlayHistory): Long

    /** 最近 N 筆播放歷史（含歌曲資訊）。 */
    @Transaction
    @Query("SELECT * FROM play_history ORDER BY playedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<PlayHistoryWithSong>>
}
