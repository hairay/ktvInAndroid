package com.hairay.ktv.data.repo

import androidx.room.withTransaction
import com.hairay.ktv.data.db.AppDatabase
import com.hairay.ktv.data.db.PlayHistory
import com.hairay.ktv.data.db.QueueItem
import com.hairay.ktv.data.db.QueueStatus
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.queue.PlayerPlaybackState
import com.hairay.ktv.data.queue.QueueEntry
import com.hairay.ktv.data.queue.QueueRestore
import com.hairay.ktv.data.queue.QueueState
import com.hairay.ktv.data.queue.QueueReorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 點歌佇列的單一真相（App scope；架構鐵則 2）——QueueViewModel 與 PlayerViewModel 都訂閱
 * [state]，UI 只送指令、轉態邏輯集中在此（規格書 §8.4）。
 *
 * 佇列的每次變動都立即寫入 queue_item（規格書 §8.4、FR-07）：重開 App 由 [restore] 復原。
 * 位置重寫一律以「整個佇列的完整 id 清單」呼叫 QueueDao.rewritePositions（DAO 契約），
 * 重排邏輯重用純函式 [QueueReorder]；復原的行→狀態映射重用純函式 [QueueRestore]。
 *
 * 併發安全：每個操作都是「讀快照 → 寫回」，全程以 [mutex] 序列化——雙擊切歌或 Ended 與
 * 手動切歌同窗競爭時，不會以舊快照行事（否則同一首歌會記兩筆 play_history、playCount+2、
 * 連跳兩首）。多段寫入另包 `withTransaction` 消除 position 瞬時重複；內部 helper 不得再取鎖
 * （Mutex 不可重入）。
 */
class QueueRepository(
    private val database: AppDatabase,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    /** song 統計（playCount）變動通知；ServiceLocator 接 SongRepository.bumpVersion 刷新熱門榜（FR-11）。 */
    private val onSongStatsChanged: () -> Unit = {},
) {

    private val queueDao get() = database.queueDao()
    private val songDao get() = database.songDao()
    private val playHistoryDao get() = database.playHistoryDao()

    /** 佇列操作序列化鎖（見類別 KDoc）。 */
    private val mutex = Mutex()

    /** 播放狀態（由本類別依佇列操作與 PlayerViewModel 回報維護；§8.4）。 */
    private val playbackState = MutableStateFlow(PlayerPlaybackState.IDLE)

    /** 佇列狀態：DB 觀察 ＋ 播放狀態合成，以 StateFlow 發布（永遠活著，供多個 VM 訂閱）。 */
    val state: StateFlow<QueueState> =
        combine(queueDao.observeQueue(), playbackState) { rows, playback ->
            // DONE 行不進狀態；PLAYING 為 current；PENDING 依 position 為待播（QueueRestore 純函式）
            val restored = QueueRestore.compute(rows.map { it.item })
            val songByItemId = rows.associate { it.item.id to it.song }
            QueueState(
                current = restored.current?.let { item ->
                    songByItemId[item.id]?.let { song -> QueueEntry(item.id, song) }
                },
                pending = restored.pending.mapNotNull { item ->
                    songByItemId[item.id]?.let { song -> QueueEntry(item.id, song) }
                },
                playerState = playback,
            )
        }.stateIn(scope, SharingStarted.Eagerly, QueueState())

    /**
     * 開機復原（App 啟動協程呼叫，規格書 §8.4、FR-07）：
     * DONE 刪除；PLAYING → current（從頭、暫停態）；無 PLAYING → IDLE（按播放時升級第一個待播）。
     */
    suspend fun restore() = mutex.withLock {
        queueDao.clearDone()
        val hasCurrent = queueDao.getAllOrdered().any { it.status == QueueStatus.PLAYING }
        playbackState.value = if (hasCurrent) PlayerPlaybackState.PAUSED else PlayerPlaybackState.IDLE
    }

    /** PlayerViewModel 依引擎實際指令（play／pause）回報播放狀態。 */
    fun setPlayerState(state: PlayerPlaybackState) {
        playbackState.value = state
    }

    /** 點歌（FR-05）：排在待播最後；佇列沒有進行中項目時直接成為目前播放並開始播放。 */
    suspend fun append(song: Song) = mutex.withLock {
        val ordered = queueDao.getAllOrdered()
        val hasActive = ordered.any { it.status != QueueStatus.DONE }
        val nextPosition = (ordered.lastOrNull()?.position ?: -1) + 1
        if (hasActive) {
            queueDao.insert(
                QueueItem(songId = song.id, position = nextPosition, status = QueueStatus.PENDING, addedAt = clock()),
            )
        } else {
            queueDao.insert(
                QueueItem(songId = song.id, position = nextPosition, status = QueueStatus.PLAYING, addedAt = clock()),
            )
            playbackState.value = PlayerPlaybackState.PLAYING
        }
    }

    /** 插播（FR-05）：插到待播第一位；佇列沒有進行中項目時直接成為目前播放。 */
    suspend fun insertNext(song: Song) = mutex.withLock {
        val ordered = queueDao.getAllOrdered()
        if (ordered.none { it.status != QueueStatus.DONE }) {
            val position = (ordered.lastOrNull()?.position ?: -1) + 1
            queueDao.insert(
                QueueItem(songId = song.id, position = position, status = QueueStatus.PLAYING, addedAt = clock()),
            )
            playbackState.value = PlayerPlaybackState.PLAYING
            return@withLock
        }
        // 插到第一個 PENDING 之前（full-order 索引）；insert＋rewritePositions 在同一交易內，
        // 徹底消除 position 瞬時重複（rewritePositions 需要完整 id 清單）
        val insertIndex = ordered.indexOfFirst { it.status == QueueStatus.PENDING }
            .let { if (it < 0) ordered.size else it }
        database.withTransaction {
            val newId = queueDao.insert(
                QueueItem(songId = song.id, position = insertIndex, status = QueueStatus.PENDING, addedAt = clock()),
            )
            queueDao.rewritePositions(ordered.map { it.id }.toMutableList().apply { add(insertIndex, newId) })
        }
    }

    /** 置頂（FR-05）：把待播項目移到待播第一位（不越過目前播放）。 */
    suspend fun moveToTop(queueItemId: Long) = mutex.withLock {
        val pendingIds = pendingIdsLocked() ?: return@withLock
        val index = pendingIds.indexOf(queueItemId)
        if (index < 0) return@withLock
        rewritePendingLocked(QueueReorder.moveToTop(pendingIds, index))
    }

    /** 拖曳排序（FR-05）：在待播清單內把 fromIndex 搬到 toIndex。 */
    suspend fun reorder(fromIndex: Int, toIndex: Int) = mutex.withLock {
        val pendingIds = pendingIdsLocked() ?: return@withLock
        rewritePendingLocked(QueueReorder.move(pendingIds, fromIndex, toIndex))
    }

    /** 刪除（FR-05）；刪除＋位置重寫在同一交易內。刪到目前播放時接續下一首（不記播放歷史）。 */
    suspend fun remove(queueItemId: Long) = mutex.withLock {
        val target = queueDao.getAllOrdered().firstOrNull { it.id == queueItemId } ?: return@withLock
        val wasCurrent = target.status == QueueStatus.PLAYING
        database.withTransaction {
            queueDao.delete(target)
            queueDao.rewritePositions(queueDao.getAllOrdered().map { it.id })
        }
        if (wasCurrent) promoteNextPendingLocked()
    }

    /** 清空佇列（FR-05）；目前播放一併移除，播放狀態回 IDLE（引擎由 PlayerViewModel 停止）。 */
    suspend fun clear() = mutex.withLock {
        queueDao.clearAll()
        playbackState.value = PlayerPlaybackState.IDLE
    }

    /**
     * 接續下一首（規格書 §8.4）：目前播放 → DONE ＋ play_history ＋ playCount+1；
     * 第一個待播 → PLAYING；佇列空 → IDLE。在單一交易內完成。
     * 無 PLAYING 行時直接升級第一個待播（供「按播放」、「失敗跳過」等情境重用，不會誤記歷史）。
     */
    suspend fun advance() = mutex.withLock {
        val ordered = queueDao.getAllOrdered()
        val current = ordered.firstOrNull { it.status == QueueStatus.PLAYING }
        val next = ordered.firstOrNull { it.status == QueueStatus.PENDING }
        database.withTransaction {
            if (current != null) {
                queueDao.updateStatus(current.id, QueueStatus.DONE)
                playHistoryDao.insert(PlayHistory(songId = current.songId, playedAt = clock()))
                songDao.incrementPlayCount(current.songId)
                onSongStatsChanged()
            }
            if (next != null) {
                queueDao.updateStatus(next.id, QueueStatus.PLAYING)
                playbackState.value = PlayerPlaybackState.PLAYING
            } else {
                playbackState.value = PlayerPlaybackState.IDLE
            }
        }
    }

    /**
     * 檔案遺失／儲存拔除（規格書 §11）：標記 isMissing 並把該歌所有佇列行移出；
     * 若移除的是目前播放則接續下一首（不記播放歷史——從未成功播放）。
     */
    suspend fun skipMissing(songId: Long) = mutex.withLock {
        songDao.setMissingByIds(listOf(songId), missing = true)
        removeBySongIdLocked(songId)
    }

    /**
     * 歌曲無法播放但非檔案問題（規格書 §11：影片無法解碼 → 跳過並記錄提示轉檔）：
     * 只把該歌移出佇列並接續下一首，**不標記 isMissing**（解碼失敗的歌要留在搜尋結果）。
     */
    suspend fun skip(songId: Long) = mutex.withLock {
        removeBySongIdLocked(songId)
    }

    /**
     * 拖曳結束一次 commit（QueuePanel 拖曳中只更新顯示暫存，FR-05）：
     * 以重排後的待播 id 清單整體重寫；order 過期（期間佇列被改）時丟棄，避免套到舊排序。
     */
    suspend fun reorderTo(newPendingOrder: List<Long>) = mutex.withLock {
        val pendingIds = pendingIdsLocked() ?: return@withLock
        if (newPendingOrder.sorted() != pendingIds.sorted()) return@withLock
        rewritePendingLocked(newPendingOrder)
    }

    /** 目前佇列中的待播 id 清單（position 順序）；無待播時 null（避免無意義重寫）。呼叫端須持鎖。 */
    private suspend fun pendingIdsLocked(): List<Long>? {
        val ids = queueDao.getAllOrdered().filter { it.status == QueueStatus.PENDING }.map { it.id }
        return ids.ifEmpty { null }
    }

    /**
     * 把重排後的待播 id 清單寫回：完整 id 清單 = 非 PENDING 行（DONE／PLAYING，保持原相對順序，
     * 在 position 上本來就排在待播之前）＋ 重排後的待播；一次 rewritePositions 保持位置連續。
     * 呼叫端須持鎖。
     */
    private suspend fun rewritePendingLocked(newPendingOrder: List<Long>) {
        val nonPendingIds = queueDao.getAllOrdered()
            .filter { it.status != QueueStatus.PENDING }
            .map { it.id }
        queueDao.rewritePositions(nonPendingIds + newPendingOrder)
    }

    /** 第一個待播升為目前播放並開始播放；沒有待播則回 IDLE。呼叫端須持鎖。 */
    private suspend fun promoteNextPendingLocked() {
        val next = queueDao.getAllOrdered().firstOrNull { it.status == QueueStatus.PENDING }
        if (next != null) {
            queueDao.updateStatus(next.id, QueueStatus.PLAYING)
            playbackState.value = PlayerPlaybackState.PLAYING
        } else {
            playbackState.value = PlayerPlaybackState.IDLE
        }
    }

    /** 把某歌的所有佇列行移出（交易內），若移除的是目前播放則接續下一首。呼叫端須持鎖。 */
    private suspend fun removeBySongIdLocked(songId: Long) {
        val items = queueDao.getAllOrdered().filter { it.songId == songId }
        if (items.isEmpty()) return
        val wasCurrent = items.any { it.status == QueueStatus.PLAYING }
        database.withTransaction {
            items.forEach { queueDao.delete(it) }
            queueDao.rewritePositions(queueDao.getAllOrdered().map { it.id })
        }
        if (wasCurrent) promoteNextPendingLocked()
    }
}
