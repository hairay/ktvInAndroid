package com.hairay.ktv.data.queue

/**
 * 佇列重排純函式（FR-05：置頂、上移、拖曳排序）。
 * 只操作 id 序列；寫回資料庫由呼叫端以 QueueDao.rewritePositions 於交易內完成。
 */
object QueueReorder {

    /**
     * 把元素從 fromIndex 搬到 toIndex，其餘元素維持相對順序。
     * 索引先夾限在合法範圍；from == to 時原序列不變。
     */
    fun <T> move(list: List<T>, fromIndex: Int, toIndex: Int): List<T> {
        if (list.isEmpty()) return list
        val from = fromIndex.coerceIn(0, list.lastIndex)
        val to = toIndex.coerceIn(0, list.lastIndex)
        if (from == to) return list
        val mutable = list.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        return mutable
    }

    /** 置頂（FR-05）。 */
    fun <T> moveToTop(list: List<T>, index: Int): List<T> = move(list, index, 0)

    /** 把重排後的 id 序列轉成 (id, 新位置) 配對，供批次寫回 position 欄。 */
    fun rewritePositions(idsInOrder: List<Long>): List<Pair<Long, Int>> =
        idsInOrder.mapIndexed { index, id -> id to index }
}
