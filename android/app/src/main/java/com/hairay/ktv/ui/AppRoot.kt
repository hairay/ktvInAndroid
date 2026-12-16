package com.hairay.ktv.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import com.hairay.ktv.ServiceLocator
import com.hairay.ktv.display.DisplayMode
import com.hairay.ktv.ui.player.PlayerControls
import com.hairay.ktv.ui.player.PlayerViewModel
import com.hairay.ktv.ui.queue.QueuePanel
import com.hairay.ktv.ui.queue.QueueViewModel
import com.hairay.ktv.ui.search.SearchPage
import com.hairay.ktv.ui.search.SearchViewModel
import com.hairay.ktv.ui.settings.SettingsPage
import com.hairay.ktv.ui.settings.SettingsViewModel
import kotlinx.coroutines.flow.StateFlow

/**
 * 全 UI 根（規格書 §9、§10、§8.5）：
 * - 寬度 ≥ 840dp：雙欄（左：搜尋／設定分頁、右：佇列面板）＋ 底部控制列；
 * - 窄螢幕：搜尋／佇列／設定 tab 切換 ＋ 底部控制列；
 * - 尚未選歌庫資料夾：中央引導卡「選擇歌庫資料夾」（SAF OpenDocumentTree，規格書 §8.1）；
 * - **顯示模式（§8.5）**：EXTERNAL（外接螢幕）→ 平板只顯示搜尋／佇列／控制列（影片在電視）；
 *   FALLBACK（備援）→ 全螢幕影片層（PlayerView 綁 App scope 同一個 player）＋半透明側欄
 *   點歌選單（可收合）。
 * 文案為繁中字面值（家用單語，KDoc 註明）。
 */
private const val WIDE_BREAKPOINT_DP = 840

@Composable
fun AppRoot(
    playerViewModel: PlayerViewModel,
    searchViewModel: SearchViewModel,
    queueViewModel: QueueViewModel,
    settingsViewModel: SettingsViewModel,
    displayMode: StateFlow<DisplayMode>,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    // SAF 資料夾選擇器（規格書 §8.1：ACTION_OPEN_DOCUMENT_TREE；授權保存在 SettingsViewModel）
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) settingsViewModel.onFolderPicked(uri)
    }

    // 播放失敗等一次性訊息 → Snackbar
    LaunchedEffect(playerViewModel) {
        playerViewModel.messages.collect { message -> snackbarHostState.showSnackbar(message) }
    }
    LaunchedEffect(settingsViewModel) {
        settingsViewModel.messages.collect { message -> snackbarHostState.showSnackbar(message) }
    }
    // 點歌／插播回饋（列表模式無實體按鈕，Snackbar 是唯一回饋）
    LaunchedEffect(searchViewModel) {
        searchViewModel.messages.collect { message -> snackbarHostState.showSnackbar(message) }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val libraryUri by settingsViewModel.libraryUri.collectAsStateWithLifecycle()
            val mode by displayMode.collectAsStateWithLifecycle()
            val isWide = maxWidth >= WIDE_BREAKPOINT_DP.dp

            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when {
                        libraryUri == null -> FolderGuideCard(
                            onPickFolder = { folderPicker.launch(null) },
                            modifier = Modifier.align(Alignment.Center),
                        )

                        mode == DisplayMode.EXTERNAL -> if (isWide) {
                            WideLayout(
                                playerViewModel = playerViewModel,
                                searchViewModel = searchViewModel,
                                queueViewModel = queueViewModel,
                                settingsViewModel = settingsViewModel,
                                displayMode = mode,
                                onPickFolder = { folderPicker.launch(null) },
                            )
                        } else {
                            NarrowLayout(
                                searchViewModel = searchViewModel,
                                queueViewModel = queueViewModel,
                                settingsViewModel = settingsViewModel,
                                displayMode = mode,
                                onPickFolder = { folderPicker.launch(null) },
                            )
                        }

                        else -> FallbackLayout(
                            searchViewModel = searchViewModel,
                            queueViewModel = queueViewModel,
                            settingsViewModel = settingsViewModel,
                            displayMode = mode,
                            onPickFolder = { folderPicker.launch(null) },
                        )
                    }
                }
                PlayerControls(playerViewModel)
            }
        }
    }
}

/** 寬螢幕：左欄（搜尋／設定）＋右欄佇列（規格書 §10 平板畫面；EXTERNAL 模式影片在電視）。 */
@Composable
private fun WideLayout(
    playerViewModel: PlayerViewModel,
    searchViewModel: SearchViewModel,
    queueViewModel: QueueViewModel,
    settingsViewModel: SettingsViewModel,
    displayMode: DisplayMode,
    onPickFolder: () -> Unit,
) {
    var leftTab by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f)) {
            TabRow(selectedTabIndex = leftTab) {
                Tab(selected = leftTab == 0, onClick = { leftTab = 0 }, text = { Text("搜尋") })
                Tab(selected = leftTab == 1, onClick = { leftTab = 1 }, text = { Text("設定") })
            }
            Box(Modifier.weight(1f)) {
                if (leftTab == 0) {
                    SearchPage(searchViewModel, Modifier.fillMaxSize())
                } else {
                    SettingsPage(settingsViewModel, displayMode, onPickFolder, Modifier.fillMaxSize())
                }
            }
        }
        VerticalDivider(Modifier.width(1.dp))
        QueuePanel(queueViewModel, Modifier.weight(1f))
    }
}

/** 窄螢幕：搜尋／佇列／設定 tab 切換（規格書 §10：手機可用於遙控）。 */
@Composable
private fun NarrowLayout(
    searchViewModel: SearchViewModel,
    queueViewModel: QueueViewModel,
    settingsViewModel: SettingsViewModel,
    displayMode: DisplayMode,
    onPickFolder: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("搜尋") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("佇列") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("設定") })
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> SearchPage(searchViewModel, Modifier.fillMaxSize())
                1 -> QueuePanel(queueViewModel, Modifier.fillMaxSize())
                else -> SettingsPage(settingsViewModel, displayMode, onPickFolder, Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * 備援模式（規格書 §8.5）：偵測不到可用外接螢幕 → 播放器全螢幕＋半透明側邊欄叫出點歌選單。
 * 影片層為 AndroidView(PlayerView) 綁 ServiceLocator 的同一個 player（App scope 單例）；
 * 側欄含搜尋／佇列／設定（半透明黑，可收合）。
 */
@Composable
private fun FallbackLayout(
    searchViewModel: SearchViewModel,
    queueViewModel: QueueViewModel,
    settingsViewModel: SettingsViewModel,
    displayMode: DisplayMode,
    onPickFolder: () -> Unit,
) {
    var drawerOpen by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        // 全螢幕影片層：綁 App scope 的同一個 player（鐵則 1）；離開組合時解除 surface，
        // 避免切換到 EXTERNAL（Presentation）時殘留舊 surface
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    player = ServiceLocator.playerEngine.player
                }
            },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        TextButton(
            onClick = { drawerOpen = !drawerOpen },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
        ) {
            Text(if (drawerOpen) "收起選單" else "點歌選單")
        }

        if (drawerOpen) {
            // 半透明側欄（§8.5 備援模式：點歌選單以半透明側邊欄叫出）
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(420.dp),
            ) {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                Column {
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("搜尋") })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("佇列") })
                        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("設定") })
                    }
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> SearchPage(searchViewModel, Modifier.fillMaxSize())
                            1 -> QueuePanel(queueViewModel, Modifier.fillMaxSize())
                            else -> SettingsPage(
                                settingsViewModel,
                                displayMode,
                                onPickFolder,
                                Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 尚未選歌庫資料夾時的中央引導卡（規格書 §8.1、FR-01）。 */
@Composable
private fun FolderGuideCard(onPickFolder: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.padding(24.dp)) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("歡迎使用家用 KTV", style = MaterialTheme.typography.titleLarge)
            Text(
                "先選擇歌庫資料夾，App 會自動掃描所有影片檔。\n" +
                    "資料夾權限會被保存，重開 App 不必重選。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Button(onClick = onPickFolder, modifier = Modifier.padding(top = 16.dp)) {
                Text("選擇歌庫資料夾")
            }
        }
    }
}
