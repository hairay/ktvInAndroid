package com.hairay.ktv.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 佇列項目狀態（規格書 §7）。 */
enum class QueueStatus { PENDING, PLAYING, DONE }

/**
 * queue_item 表：點歌佇列（規格書 §7）。
 * 每次佇列變動都寫入資料庫，重開 App 依 status 與 position 復原（§8.4、FR-07）。
 */
@Entity(
    tableName = "queue_item",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("songId"),
        Index("position"),
    ],
)
data class QueueItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** 對應 song.id。 */
    val songId: Long,
    /** 佇列順序（0 起，連續重編）。 */
    val position: Int,
    val status: QueueStatus = QueueStatus.PENDING,
    /** 加入時間（epoch ms）。 */
    val addedAt: Long,
)
