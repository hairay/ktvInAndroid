package com.hairay.ktv.ui.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.repo.SongRepository

/**
 * 搜尋頁（規格書 §9、§10）：搜尋框、**注音鍵盤**（toggle、聲母韻母網格＋空白／刪除，§9）、
 * 語言 chips（分類入口）、字數選單、快捷列（全部／最愛／最近／熱門）、**歌手入口**（§9：
 * 歌手清單→點選以歌手篩選）、結果卡（歌名／歌手／語言徽章／⭐最愛／插播／點歌）；
 * **列表模式**（「列表選擇方式」）：緊湊單行列表一列一首歌（⭐＋歌名＋歌手），
 * 點擊列＝點歌、長按＝插播，一屏可掃更多歌，與結果卡以 chip 切換；
 * 空結果顯示「找不到歌曲」。點歌／插播以 Snackbar 回饋（AppRoot 統一顯示）。
 */
private val LANGUAGES = listOf("國語", "台語", "粵語", "英語")

/** 注音符號鍵：聲母 21＋韻母（含介音）16（規格書 §8.2 第一版僅國語注音）。 */
private val ZHUYIN_KEYS = listOf(
    "ㄅ", "ㄆ", "ㄇ", "ㄈ", "ㄉ", "ㄊ", "ㄋ", "ㄌ", "ㄍ", "ㄎ", "ㄏ",
    "ㄐ", "ㄑ", "ㄒ", "ㄓ", "ㄔ", "ㄕ", "ㄖ", "ㄗ", "ㄘ", "ㄙ",
    "ㄧ", "ㄨ", "ㄩ", "ㄚ", "ㄛ", "ㄜ", "ㄝ", "ㄞ", "ㄟ", "ㄠ", "ㄡ",
    "ㄢ", "ㄣ", "ㄤ", "ㄥ", "ㄦ",
)

private val TITLE_LENGTH_OPTIONS: List<Pair<Int?, String>> = buildList {
    add(null to "全部字數")
    (2..9).forEach { add(it to "$it 字") }
}

@Composable
fun SearchPage(viewModel: SearchViewModel, modifier: Modifier = Modifier) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val titleLength by viewModel.titleLength.collectAsStateWithLifecycle()
    val quickFilter by viewModel.quickFilter.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val artistMode by viewModel.artistMode.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val artistFilter by viewModel.artistFilter.collectAsStateWithLifecycle()
    val listMode by viewModel.listMode.collectAsStateWithLifecycle()
    var zhuyinKeyboardOn by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().padding(12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            label = { Text("歌名／歌手／拼音／注音") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // 注音鍵盤 toggle（規格 §9 搜尋區：注音鍵盤）
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = zhuyinKeyboardOn,
                onClick = { zhuyinKeyboardOn = !zhuyinKeyboardOn },
                label = { Text("注音鍵盤 ㄅ") },
            )
            FilterChip(
                selected = artistMode,
                onClick = { viewModel.onArtistModeChange(!artistMode) },
                label = { Text("歌手") },
            )
            artistFilter?.let { selected ->
                FilterChip(
                    selected = true,
                    onClick = { viewModel.onArtistSelected(null) },
                    label = { Text("歌手：$selected ✕") },
                )
            }
            Spacer(Modifier.weight(1f))
            // 結果呈現切換：卡片 ↔ 緊湊列表（列表選擇方式）
            FilterChip(
                selected = listMode,
                onClick = { viewModel.onListModeChange(!listMode) },
                label = { Text(if (listMode) "列表" else "卡片") },
            )
        }

        // 快捷列（FR-11）
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = quickFilter == SongRepository.QuickFilter.ALL,
                onClick = { viewModel.onQuickFilterChange(SongRepository.QuickFilter.ALL) },
                label = { Text("全部") },
            )
            FilterChip(
                selected = quickFilter == SongRepository.QuickFilter.FAVORITES,
                onClick = { viewModel.onQuickFilterChange(SongRepository.QuickFilter.FAVORITES) },
                label = { Text("最愛") },
            )
            FilterChip(
                selected = quickFilter == SongRepository.QuickFilter.RECENT,
                onClick = { viewModel.onQuickFilterChange(SongRepository.QuickFilter.RECENT) },
                label = { Text("最近") },
            )
            FilterChip(
                selected = quickFilter == SongRepository.QuickFilter.HOT,
                onClick = { viewModel.onQuickFilterChange(SongRepository.QuickFilter.HOT) },
                label = { Text("熱門") },
            )
        }

        // 語言 chips ＋ 字數選單
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = language == null,
                onClick = { viewModel.onLanguageChange(null) },
                label = { Text("全部語言") },
            )
            LANGUAGES.forEach { lang ->
                FilterChip(
                    selected = language == lang,
                    onClick = { viewModel.onLanguageChange(lang) },
                    label = { Text(lang) },
                )
            }
            Spacer(Modifier.weight(1f))
            TitleLengthMenu(
                selected = titleLength,
                onSelect = viewModel::onTitleLengthChange,
            )
        }

        if (zhuyinKeyboardOn) {
            ZhuyinKeyboard(
                onInsert = { symbol -> viewModel.onQueryChange(query + symbol) },
                onBackspace = { viewModel.onQueryChange(query.dropLast(1)) },
            )
        }

        when {
            artistMode -> ArtistList(
                artists = artists,
                onSelected = { viewModel.onArtistSelected(it) },
                modifier = Modifier.weight(1f),
            )

            results.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("找不到歌曲", style = MaterialTheme.typography.titleMedium)
                Text(
                    "換個關鍵字，或改用拼音／注音首碼試試",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> if (listMode) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "點擊＝點歌、長按＝插播；⭐ 切換最愛",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    LazyColumn(Modifier.weight(1f)) {
                        items(results, key = { it.id }) { song ->
                            SongRow(
                                song = song,
                                onInsertNext = { viewModel.addToQueue(song, insertNext = true) },
                                onAppend = { viewModel.addToQueue(song, insertNext = false) },
                                onToggleFavorite = { viewModel.toggleFavorite(song) },
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(results, key = { it.id }) { song ->
                        SongCard(
                            song = song,
                            onInsertNext = { viewModel.addToQueue(song, insertNext = true) },
                            onAppend = { viewModel.addToQueue(song, insertNext = false) },
                            onToggleFavorite = { viewModel.toggleFavorite(song) },
                        )
                    }
                }
            }
        }
    }
}

/** 歌手清單（規格 §9 歌手入口）：點選以歌手篩選歌曲。 */
@Composable
private fun ArtistList(artists: List<String>, onSelected: (String) -> Unit, modifier: Modifier = Modifier) {
    if (artists.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("還沒有歌手資料", style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(artists) { artist ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(artist, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { onSelected(artist) }) { Text("選擇") }
                }
            }
        }
    }
}

/** 簡易注音鍵盤（規格 §9）：聲母韻母網格＋空白鍵＋刪除鍵；點擊插入搜尋框。 */
@Composable
private fun ZhuyinKeyboard(onInsert: (String) -> Unit, onBackspace: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ZHUYIN_KEYS.chunked(ZHUYIN_ROW_SIZE).forEach { rowKeys ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                rowKeys.forEach { key ->
                    OutlinedButton(
                        onClick = { onInsert(key) },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text(key) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = { onInsert(" ") }, modifier = Modifier.weight(1f)) { Text("空白") }
            OutlinedButton(onClick = onBackspace, modifier = Modifier.weight(1f)) { Text("刪除") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TitleLengthMenu(selected: Int?, onSelect: (Int?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = TITLE_LENGTH_OPTIONS.first { it.first == selected }.second
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = label,
            onValueChange = {},
            readOnly = true,
            label = { Text("字數") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            // material3 1.3.0（BOM 2024.09.02）：menuAnchor(MenuAnchorType) 新 API（1.4.0 起改名
            // ExposedDropdownMenuAnchorType）；查證見 README
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).width(150.dp),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TITLE_LENGTH_OPTIONS.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** 結果卡：歌名／歌手／語言徽章／⭐最愛／[插播][點歌]（規格書 §9 結果列表）。 */
@Composable
private fun SongCard(
    song: Song,
    onInsertNext: () -> Unit,
    onAppend: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        song.language,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (song.isFavorite) Icons.Filled.Star else Icons.Outlined.Star,
                    contentDescription = if (song.isFavorite) "取消最愛" else "加入最愛",
                    tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onInsertNext) { Text("插播") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onAppend) { Text("點歌") }
        }
    }
}

/**
 * 緊湊單行列表列（列表選擇方式）：一列一首歌——⭐最愛、歌名（權重）、歌手，
 * 列尾細分隔線；點擊列＝點歌（append）、長按＝插播（insertNext）、點⭐＝切換最愛。
 * 點歌／插播結果經 SearchViewModel.messages → AppRoot Snackbar 回饋。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(
    song: Song,
    onInsertNext: () -> Unit,
    onAppend: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onAppend, onLongClick = onInsertNext)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (song.isFavorite) Icons.Filled.Star else Icons.Outlined.Star,
                contentDescription = if (song.isFavorite) "取消最愛" else "加入最愛",
                tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onToggleFavorite)
                    .padding(10.dp),
            )
            Text(
                song.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp),
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.6f),
            )
        }
        HorizontalDivider()
    }
}

private const val ZHUYIN_ROW_SIZE = 10
