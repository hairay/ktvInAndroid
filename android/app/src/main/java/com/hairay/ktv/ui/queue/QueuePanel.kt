package com.hairay.ktv.ui.queue

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hairay.ktv.data.queue.PlayerPlaybackState
import com.hairay.ktv.data.queue.QueueEntry
import com.hairay.ktv.data.queue.QueueState
import com.hairay.ktv.data.queue.QueueReorder
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * 佇列面板（規格書 §9、FR-05）：當前播放卡＋待播清單（序號／歌名歌手／置頂／刪除）＋拖曳排序。
 * 拖曳用 sh.calvin.reorderable 2.4.3（長按開始拖曳，與按鈕點擊不衝突；版本查證見 libs.versions.toml）。
 * LazyColumn 內只有待播項目，from/to 索引直接對應待播清單索引。
 */
@Composable
fun QueuePanel(viewModel: QueueViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("佇列", style = MaterialTheme.typography.titleLarge)
            Text(
                "　待播 ${state.pending.size} 首",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = viewModel::clear,
                enabled = state.current != null || state.pending.isNotEmpty(),
            ) { Text("清空") }
        }

        CurrentPlayingCard(state)

        if (state.pending.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("待播清單是空的", style = MaterialTheme.typography.titleMedium)
                Text(
                    "從搜尋頁點歌吧",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            PendingList(viewModel, state, Modifier.weight(1f))
        }
    }
}

/** 當前播放卡（規格書 §9 佇列面板：目前播放）。 */
@Composable
private fun CurrentPlayingCard(state: QueueState) {
    Card(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (state.playerState) {
                        PlayerPlaybackState.PLAYING -> "目前播放"
                        PlayerPlaybackState.PAUSED -> "已暫停"
                        PlayerPlaybackState.ENDED -> "已播畢"
                        PlayerPlaybackState.IDLE -> "待機中"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val current = state.current
            if (current == null) {
                Text(
                    "沒有正在播放的歌曲",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(current.song.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    current.song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 待播清單：長按拖曳排序（拖曳中只更新顯示暫存、結束一次 commit）、置頂、刪除（FR-05）。 */
@Composable
private fun PendingList(viewModel: QueueViewModel, state: QueueState, modifier: Modifier = Modifier) {
    val lazyListState: LazyListState = rememberLazyListState()

    // 拖曳中的顯示暫存順序：拖曳結束（onDragStopped）一次 commit 到 Repository，
    // 避免拖曳中每次 onMove 都整表重寫 DB；非拖曳時顯示 Repository 的順序
    var dragOrder by remember { mutableStateOf<List<QueueEntry>?>(null) }

    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val current = dragOrder ?: state.pending
        dragOrder = QueueReorder.move(current, from.index, to.index)
    }
    val displayedPending = dragOrder ?: state.pending

    LazyColumn(
        state = lazyListState,
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(displayedPending, key = { _, entry -> entry.queueItemId }) { index, entry ->
            ReorderableItem(reorderableState, key = entry.queueItemId) { isDragging ->
                val elevation by animateDpAsState(if (isDragging) 8.dp else 2.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .longPressDraggableHandle(
                            onDragStopped = {
                                dragOrder?.let { viewModel.commitReorder(it) }
                                dragOrder = null
                            },
                        ),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = elevation,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(32.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(entry.song.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                entry.song.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.moveToTop(entry.queueItemId) }) {
                            Icon(Icons.Filled.VerticalAlignTop, contentDescription = "置頂")
                        }
                        IconButton(onClick = { viewModel.remove(entry.queueItemId) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "刪除")
                        }
                    }
                }
            }
        }
    }
}
