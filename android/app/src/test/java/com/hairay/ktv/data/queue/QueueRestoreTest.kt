package com.hairay.ktv.data.queue

import com.hairay.ktv.data.db.QueueItem
import com.hairay.ktv.data.db.QueueStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 開機復原「行 → 狀態」映射測試（規格書 §8.4、FR-07）。 */
class QueueRestoreTest {

    private fun item(id: Long, position: Int, status: QueueStatus) =
        QueueItem(id = id, songId = id * 100, position = position, status = status, addedAt = 0L)

    @Test
    fun `DONE_PENDING_PLAYING 混合`() {
        val result = QueueRestore.compute(
            listOf(
                item(id = 1, position = 0, status = QueueStatus.DONE),
                item(id = 2, position = 1, status = QueueStatus.PLAYING),
                item(id = 3, position = 2, status = QueueStatus.PENDING),
                item(id = 4, position = 3, status = QueueStatus.PENDING),
            ),
        )
        assertEquals(2L, result.current?.id)
        assertEquals(listOf(3L, 4L), result.pending.map { it.id })
        assertEquals(listOf(1L), result.removedIds)
    }

    @Test
    fun `全 DONE 時無 current 無 pending`() {
        val result = QueueRestore.compute(
            listOf(
                item(id = 1, position = 0, status = QueueStatus.DONE),
                item(id = 2, position = 1, status = QueueStatus.DONE),
            ),
        )
        assertNull(result.current)
        assertEquals(emptyList<QueueItem>(), result.pending)
        assertEquals(listOf(1L, 2L), result.removedIds)
    }

    @Test
    fun `無 PLAYING 時 current 為 null 且 pending 依序保留`() {
        val result = QueueRestore.compute(
            listOf(
                item(id = 1, position = 0, status = QueueStatus.PENDING),
                item(id = 2, position = 1, status = QueueStatus.PENDING),
                item(id = 3, position = 2, status = QueueStatus.DONE),
            ),
        )
        assertNull(result.current)
        assertEquals(listOf(1L, 2L), result.pending.map { it.id })
        assertEquals(listOf(3L), result.removedIds)
    }

    @Test
    fun `空表回傳空狀態`() {
        val result = QueueRestore.compute(emptyList())
        assertNull(result.current)
        assertEquals(emptyList<QueueItem>(), result.pending)
        assertEquals(emptyList<Long>(), result.removedIds)
    }

    @Test
    fun `position 未排序的輸入也依 position 解讀`() {
        val result = QueueRestore.compute(
            listOf(
                item(id = 5, position = 3, status = QueueStatus.PENDING),
                item(id = 6, position = 1, status = QueueStatus.PLAYING),
                item(id = 7, position = 2, status = QueueStatus.PENDING),
            ),
        )
        assertEquals(6L, result.current?.id)
        assertEquals(listOf(7L, 5L), result.pending.map { it.id })
        assertEquals(emptyList<Long>(), result.removedIds)
    }

    @Test
    fun `多餘的 PLAYING 防禦性降級為 pending`() {
        val result = QueueRestore.compute(
            listOf(
                item(id = 1, position = 0, status = QueueStatus.PLAYING),
                item(id = 2, position = 1, status = QueueStatus.PLAYING),
                item(id = 3, position = 2, status = QueueStatus.PENDING),
            ),
        )
        assertEquals(1L, result.current?.id)
        assertEquals(listOf(3L, 2L), result.pending.map { it.id })
        assertEquals(emptyList<Long>(), result.removedIds)
    }
}
