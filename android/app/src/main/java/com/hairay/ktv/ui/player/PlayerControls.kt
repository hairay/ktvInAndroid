package com.hairay.ktv.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hairay.ktv.data.queue.PlayerPlaybackState
import com.hairay.ktv.domain.VocalPreference

/**
 * 控制列（規格書 §9、FR-06）：▶/⏸、切歌、重唱、音量 slider、升降 Key（−/+ 半音、顯示如 +2、歸零）、
 * **原唱／伴唱 chips**（階段 C 起引擎支援：supportsAudioMode=true，聲道複製＋雙音軌選軌；規格 §9
 * 控制列僅此兩個選項，預設伴唱——家用 KTV 慣例）。
 */
@Composable
fun PlayerControls(viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.queueState.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val keyShift by viewModel.keyShift.collectAsStateWithLifecycle()
    val vocalPreference by viewModel.vocalPreference.collectAsStateWithLifecycle()
    val isPlaying = state.playerState == PlayerPlaybackState.PLAYING

    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 播放／暫停（大按鈕，§5 可用性）
                FilledIconButton(
                    onClick = viewModel::playPause,
                    modifier = Modifier.size(64.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "暫停" else "播放",
                    )
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalIconButton(onClick = viewModel::next) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "切歌")
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(onClick = viewModel::replay) {
                    Icon(Icons.Filled.Replay, contentDescription = "重唱")
                }
                Spacer(Modifier.width(16.dp))
                // 音量（FR-06）
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.VolumeUp,
                        contentDescription = "音量",
                        modifier = Modifier.size(24.dp),
                    )
                    Slider(
                        value = volume,
                        onValueChange = viewModel::setVolume,
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
            }

            if (viewModel.supportsAudioMode) {
                // 原唱／伴唱（規格書 §9 控制列；僅此兩個選項，預設伴唱）
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("原唱／伴唱", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(12.dp))
                    FilterChip(
                        selected = vocalPreference == VocalPreference.BACKING,
                        onClick = { viewModel.setVocalPreference(VocalPreference.BACKING) },
                        label = { Text("伴唱") },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = vocalPreference == VocalPreference.ORIGINAL,
                        onClick = { viewModel.setVocalPreference(VocalPreference.ORIGINAL) },
                        label = { Text("原唱") },
                    )
                }
            }

            if (viewModel.supportsKeyShift) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("升降 Key", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(12.dp))
                    OutlinedIconButton(onClick = viewModel::decreaseKey) {
                        Icon(Icons.Filled.Remove, contentDescription = "降 Key")
                    }
                    Text(
                        if (keyShift > 0) "+$keyShift" else "$keyShift",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    OutlinedIconButton(onClick = viewModel::increaseKey) {
                        Icon(Icons.Filled.Add, contentDescription = "升 Key")
                    }
                    TextButton(onClick = viewModel::resetKey) { Text("歸零") }
                    Spacer(Modifier.weight(1f))
                    // 線上歌曲不支援升降 Key 與原唱／伴唱時，介面須明確標示（規格書 §8.7）；
                    // 目前純本機，Key 與原唱／伴唱皆可用（升降 Key 夾限 -6..+6，KeyShift.kt）。
                }
            }
        }
    }
}
