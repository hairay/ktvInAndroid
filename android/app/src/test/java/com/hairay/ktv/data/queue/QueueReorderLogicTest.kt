package com.hairay.ktv.data.queue

import org.junit.Assert.assertEquals
import org.junit.Test

/** QueueReorder 純函式測試（FR-05：拖曳排序、置頂、上移）。 */
class QueueReorderLogicTest {

    @Test
    fun `拖曳往上`() {
        assertEquals(listOf(3L, 1L, 2L, 4L, 5L), QueueReorder.move(listOf(1L, 2L, 3L, 4L, 5L), fromIndex = 2, toIndex = 0))
    }

    @Test
    fun `拖曳往下`() {
        assertEquals(listOf(2L, 3L, 4L, 1L, 5L), QueueReorder.move(listOf(1L, 2L, 3L, 4L, 5L), fromIndex = 0, toIndex = 3))
    }

    @Test
    fun `置頂`() {
        assertEquals(listOf(4L, 1L, 2L, 3L, 5L), QueueReorder.moveToTop(listOf(1L, 2L, 3L, 4L, 5L), index = 3))
    }

    @Test
    fun `原地不動`() {
        val list = listOf(1L, 2L, 3L)
        assertEquals(list, QueueReorder.move(list, fromIndex = 1, toIndex = 1))
    }

    @Test
    fun `索引夾限在合法範圍`() {
        val list = listOf(1L, 2L, 3L)
        assertEquals(list, QueueReorder.move(list, fromIndex = -1, toIndex = 0))
        assertEquals(listOf(1L, 2L, 3L), QueueReorder.move(list, fromIndex = 2, toIndex = 99))
    }

    @Test
    fun `重寫位置配對`() {
        assertEquals(
            listOf(7L to 0, 3L to 1, 9L to 2),
            QueueReorder.rewritePositions(listOf(7L, 3L, 9L)),
        )
    }
}
