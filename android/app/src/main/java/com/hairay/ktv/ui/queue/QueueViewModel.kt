package com.hairay.ktv.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hairay.ktv.data.queue.QueueEntry
import com.hairay.ktv.data.queue.QueueState
import com.hairay.ktv.data.repo.QueueRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * 佇列面板（規格書 §9、FR-05）：訂閱 QueueRepository 的單一真相（鐵則 2），
 * UI 指令（拖曳重排結果、置頂、刪除、清空）轉發 Repository；寫入與轉態都在 Repository。
 * 拖曳期間 UI 只更新本地暫存順序，**拖曳結束才一次 commit**（[commitReorder]），
 * 避免拖曳中連續整表重寫 DB；置頂／刪除直接轉發（不經緩衝）。
 */
class QueueViewModel(private val queueRepository: QueueRepository) : ViewModel() {

    val state: StateFlow<QueueState> = queueRepository.state

    /** 拖曳結束一次 commit：把 UI 顯示的最終順序寫回 QueueRepository。 */
    fun commitReorder(newOrder: List<QueueEntry>) {
        viewModelScope.launch {
            queueRepository.reorderTo(newOrder.map { it.queueItemId })
        }
    }

    fun moveToTop(queueItemId: Long) {
        viewModelScope.launch { queueRepository.moveToTop(queueItemId) }
    }

    fun remove(queueItemId: Long) {
        viewModelScope.launch { queueRepository.remove(queueItemId) }
    }

    fun clear() {
        viewModelScope.launch { queueRepository.clear() }
    }
}
