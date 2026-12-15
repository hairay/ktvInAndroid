package com.hairay.ktv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.scanner.LibraryScanner
import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.display.DisplayMode

/**
 * 設定頁（規格書 §9 設定頁）：歌庫資料夾（現況＋重選＋重掃＋進度條）、顯示模式現況（§8.5）、
 * 拼音注音修正入口（FR-12）、預設聲道結構與雙音軌伴唱軌（§8.6）、預設音量、
 * 關於（FFmpeg 轉檔提示）。選資料夾的 SAF picker 由 AppRoot 持有，經 [onPickFolder] 叫起。
 */
@Composable
fun SettingsPage(
    viewModel: SettingsViewModel,
    displayMode: DisplayMode,
    onPickFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val libraryUri by viewModel.libraryUri.collectAsStateWithLifecycle()
    val scanProgress by viewModel.scanProgress.collectAsStateWithLifecycle()
    val defaultVolume by viewModel.defaultVolume.collectAsStateWithLifecycle()
    val defaultAudioMode by viewModel.defaultAudioMode.collectAsStateWithLifecycle()
    val dualTrackBackingIndex by viewModel.dualTrackBackingIndex.collectAsStateWithLifecycle()
    val correctionQuery by viewModel.correctionQuery.collectAsStateWithLifecycle()
    val correctionResults by viewModel.correctionResults.collectAsStateWithLifecycle()
    val correctingSong by viewModel.correctingSong.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        // ── 顯示模式（§8.5）────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("顯示模式", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (displayMode == DisplayMode.EXTERNAL) {
                        "外接螢幕：影片顯示在電視（Presentation）"
                    } else {
                        "備援模式：本機全螢幕影片＋半透明點歌側欄"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        // ── 歌庫資料夾 ─────────────────────────────────────────────
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("歌庫資料夾", style = MaterialTheme.typography.titleMedium)
                Text(
                    libraryUri?.let { prettyUri(it) } ?: "尚未設定",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(Modifier.padding(top = 8.dp)) {
                    Button(onClick = onPickFolder) { Text(libraryUri?.let { "重選資料夾" } ?: "選擇歌庫資料夾") }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = viewModel::rescan,
                        enabled = libraryUri != null &&
                            scanProgress.state != LibraryScanner.ScanState.RUNNING,
                    ) { Text("重新掃描") }
                }
                when (scanProgress.state) {
                    LibraryScanner.ScanState.RUNNING -> {
                        val total = scanProgress.estimatedTotal
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = {
                                    (scanProgress.processedFiles.toFloat() / total).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                        }
                        Text(
                            "掃描中：${scanProgress.processedFiles} / ${scanProgress.estimatedTotal}（新增 ${scanProgress.addedCount}、更新 ${scanProgress.updatedCount}）",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    LibraryScanner.ScanState.DONE -> Text(
                        buildString {
                            append("掃描完成：新增 ${scanProgress.addedCount}、更新 ${scanProgress.updatedCount}、標記遺失 ${scanProgress.markedMissingCount}")
                            scanProgress.message?.let { append("；$it") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )

                    LibraryScanner.ScanState.FAILED -> Text(
                        "掃描失敗：${scanProgress.message ?: "未知錯誤"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 12.dp),
                    )

                    LibraryScanner.ScanState.IDLE -> Unit
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ── 拼音／注音修正（FR-12）────────────────────────────────
        Text("拼音／注音修正", style = MaterialTheme.typography.titleMedium)
        Text(
            "多音字（例如「樂」「行」）索引可能出錯；搜尋歌曲後直接修正首碼，修正結果重掃描不會覆蓋。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        OutlinedTextField(
            value = correctionQuery,
            onValueChange = viewModel::onCorrectionQueryChange,
            label = { Text("搜尋要修正的歌曲") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().height(240.dp).padding(top = 8.dp)) {
            items(correctionResults, key = { it.id }) { song ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = { viewModel.startCorrection(song) }) { Text("修正") }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ── 音效 ─────────────────────────────────────────────────
        Text("音效", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("預設音量", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = defaultVolume,
                onValueChange = viewModel::setDefaultVolume,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
        }

        // 預設聲道結構（§8.6）：掃描新歌時寫入 song.audioMode
        Text(
            "預設聲道結構（新歌掃描採用；沿用家用 KTV 慣例：左聲道=伴唱、右聲道=原唱）",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = defaultAudioMode == AudioMode.LEFT_IS_BACKING,
                onClick = { viewModel.setDefaultAudioMode(AudioMode.LEFT_IS_BACKING) },
                label = { Text("左=伴唱") },
            )
            FilterChip(
                selected = defaultAudioMode == AudioMode.RIGHT_IS_BACKING,
                onClick = { viewModel.setDefaultAudioMode(AudioMode.RIGHT_IS_BACKING) },
                label = { Text("右=伴唱") },
            )
            FilterChip(
                selected = defaultAudioMode == AudioMode.STEREO,
                onClick = { viewModel.setDefaultAudioMode(AudioMode.STEREO) },
                label = { Text("立體聲") },
            )
            FilterChip(
                selected = defaultAudioMode == AudioMode.DUAL_TRACK,
                onClick = { viewModel.setDefaultAudioMode(AudioMode.DUAL_TRACK) },
                label = { Text("雙音軌") },
            )
        }

        // 雙音軌伴唱軌 index（§8.6）：假設第二軌是伴唱，不符時在此改
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("雙音軌伴唱軌：", style = MaterialTheme.typography.bodyMedium)
            FilterChip(
                selected = dualTrackBackingIndex == 0,
                onClick = { viewModel.setDualTrackBackingIndex(0) },
                label = { Text("第 1 軌") },
            )
            FilterChip(
                selected = dualTrackBackingIndex == 1,
                onClick = { viewModel.setDualTrackBackingIndex(1) },
                label = { Text("第 2 軌") },
            )
            Text(
                "（單音軌檔案播放時自動退化為立體聲）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        // ── 關於 ─────────────────────────────────────────────────
        Text("關於", style = MaterialTheme.typography.titleMedium)
        Text(
            "家用 KTV 點歌系統（Android 單機版）\n" +
                "舊歌庫的 .mpg 需先以 FFmpeg 轉為 H.264 + AAC 的 MP4 才能播放；\n" +
                "無法播放的歌曲會自動跳過並標記為遺失。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    correctingSong?.let { song ->
        CorrectionDialog(
            song = song,
            onSave = viewModel::saveCorrection,
            onDismiss = viewModel::dismissCorrection,
        )
    }
}

/** 拼音／注音修正 dialog（規格書 §9、FR-12）：兩欄輸入，預填現值。 */
@Composable
private fun CorrectionDialog(
    song: Song,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    // 文案為繁中字面值（家用單語，KDoc 註明）
    var pinyin by rememberSaveable(song.id) { mutableStateOf(song.pinyinInitials) }
    var zhuyin by rememberSaveable(song.id) { mutableStateOf(song.zhuyinInitials) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修正拼音／注音") },
        text = {
            Column {
                Text(song.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pinyin,
                    onValueChange = { pinyin = it },
                    label = { Text("拼音首碼（如：XJ）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                OutlinedTextField(
                    value = zhuyin,
                    onValueChange = { zhuyin = it },
                    label = { Text("注音首碼（如：ㄒㄐ）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(pinyin, zhuyin) },
                enabled = pinyin.isNotBlank() || zhuyin.isNotBlank(),
            ) { Text("儲存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** SAF URI 取最後一段（通常為資料夾名）顯示；解析失敗回原字串。 */
private fun prettyUri(uri: String): String =
    runCatching { android.net.Uri.parse(uri).lastPathSegment }.getOrNull() ?: uri
