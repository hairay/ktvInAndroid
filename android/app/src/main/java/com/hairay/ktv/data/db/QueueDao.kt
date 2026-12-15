package com.hairay.ktv.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** 佇列項目含對應歌曲（列表顯示歌名／歌手用）。 */
data class QueueItemWithSong(
    @Embedded val item: QueueItem,
    @Relation(parentColumn = "songId", entityColumn = "id")
    val song: Song,
)

/**
 * queue_item 表的資料存取（規格書 §7）。
 * 佇列的每次變動都寫入資料庫（§8.4）；重開 App 後依 status 與 position 復原（FR-07）。
 */
@Dao
interface QueueDao {

    /** 佇列全表依 position 排序（含歌曲資訊，供 UI 觀察）。 */
    @Transaction
    @Query("SELECT * FROM queue_item ORDER BY position ASC")
    fun observeQueue(): Flow<List<QueueItemWithSong>>

    /** 佇列全表依 position 排序（純資料，供重排邏輯使用）。 */
    @Query("SELECT * FROM queue_item ORDER BY position ASC")
    suspend fun getAllOrdered(): List<QueueItem>

    @Insert
    suspend fun insert(item: QueueItem): Long

    @Insert
    suspend fun insertAll(items: List<QueueItem>): List<Long>

    @Update
    suspend fun update(item: QueueItem)

    @Delete
    suspend fun delete(item: QueueItem)

    @Query("UPDATE queue_item SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: Long, position: Int)

    @Query("UPDATE queue_item SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: QueueStatus)

    @Query("SELECT MAX(position) FROM queue_item WHERE status != 'DONE'")
    suspend fun maxActivePosition(): Int?

    @Query("SELECT COUNT(*) FROM queue_item WHERE status != 'DONE'")
    suspend fun countActive(): Int

    /**
     * 批次位置重寫：把整個佇列按 idsInOrder 重新編號（0 起）。
     * 前提：idsInOrder 必須是整個佇列的完整 id 清單——漏傳任一項，該項會殘留舊 position，
     * 造成位置重複或不連續。
     * 必須在單一交易內完成，避免中途狀態被讀到或當機造成位置不連續。
     */
    @Transaction
    suspend fun rewritePositions(idsInOrder: List<Long>) {
        idsInOrder.forEachIndexed { index, id -> updatePosition(id, index) }
    }

    /** 開機清除已播放完成的項目（保留待播佇列供復原）。 */
    @Query("DELETE FROM queue_item WHERE status = 'DONE'")
    suspend fun clearDone()

    /** 清空整個佇列（FR-05）。 */
    @Query("DELETE FROM queue_item")
    suspend fun clearAll()
}
