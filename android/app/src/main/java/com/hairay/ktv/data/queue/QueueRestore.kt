package com.hairay.ktv.data.queue

import com.hairay.ktv.data.db.QueueItem
import com.hairay.ktv.data.db.QueueStatus
import com.hairay.ktv.data.db.Song

/** 播放狀態（規格書 §8.4：IDLE、PLAYING、PAUSED、ENDED）。 */
enum class PlayerPlaybackState { IDLE, PLAYING, PAUSED, ENDED }

/** 佇列中的一個項目（queue_item 行＋對應歌曲）。 */
data class QueueEntry(val queueItemId: Long, val song: Song)

/** 佇列整體狀態：QueueRepository 以 StateFlow 發布的單一真相快照（規格書 §8.4）。 */
data class QueueState(
    val current: QueueEntry? = null,
    val pending: List<QueueEntry> = emptyList(),
    val playerState: PlayerPlaybackState = PlayerPlaybackState.IDLE,
)

/** 開機復原的映射結果（純資料，供測試與 QueueRepository 使用）。 */
data class QueueRestoreResult(
    /** 復原為「目前播放」的 PLAYING 行（從頭、暫停態續播）；無則 null。 */
    val current: QueueItem? = null,
    /** 依 position 依序的待播清單。 */
    val pending: List<QueueItem> = emptyList(),
    /** 應從資料庫刪除的 DONE 行 id。 */
    val removedIds: List<Long> = emptyList(),
)

/**
 * 開機復原的「行 → 狀態」映射（純函式，規格書 §8.4、FR-07），抽出以便 JVM 測試：
 * - DONE：不復原，列入刪除集；
 * - PLAYING：position 最小的一筆為 current；多餘的 PLAYING 屬異常資料，防禦性降級為 pending（排在待播之後）；
 * - PENDING：依 position 依序為待播清單；
 * - 無 PLAYING 時 current 為 null（播放器回 IDLE；按播放時把第一個 pending 升為 current）。
 */
object QueueRestore {

    fun compute(items: List<QueueItem>): QueueRestoreResult {
        val ordered = items.sortedBy { it.position }
        val removed = ordered.filter { it.status == QueueStatus.DONE }.map { it.id }
        val playing = ordered.filter { it.status == QueueStatus.PLAYING }
        val pending = ordered.filter { it.status == QueueStatus.PENDING } + playing.drop(1)
        return QueueRestoreResult(
            current = playing.firstOrNull(),
            pending = pending,
            removedIds = removed,
        )
    }
}
