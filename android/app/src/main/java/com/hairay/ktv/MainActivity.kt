package com.hairay.ktv

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hairay.ktv.display.DisplayController
import com.hairay.ktv.ui.AppRoot
import com.hairay.ktv.ui.player.PlayerViewModel
import com.hairay.ktv.ui.queue.QueueViewModel
import com.hairay.ktv.ui.search.SearchViewModel
import com.hairay.ktv.ui.settings.SettingsViewModel
import com.hairay.ktv.ui.theme.KtvTheme

/**
 * 單一 Activity：全 UI 由 Compose 提供（規格書 §6、§10）。
 * 依賴全部從 ServiceLocator 取（手寫注入，規格書未採 DI 框架）。
 * SAF 資料夾選擇（OpenDocumentTree）與 takePersistableUriPermission 在 AppRoot/SettingsViewModel。
 */
class MainActivity : ComponentActivity() {

    /** Activity scope：外接螢幕／備援模式管理（規格書 §8.5；onStart/onStop 綁生命週期）。 */
    private lateinit var displayController: DisplayController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        displayController = DisplayController(
            activity = this,
            queueRepository = ServiceLocator.queueRepository,
            songRepository = ServiceLocator.songRepository,
            engine = ServiceLocator.playerEngine,
        )
        setContent {
            KtvTheme {
                val playerViewModel: PlayerViewModel = viewModel {
                    PlayerViewModel(
                        engine = ServiceLocator.playerEngine,
                        queueRepository = ServiceLocator.queueRepository,
                        settingsRepository = ServiceLocator.settingsRepository,
                    )
                }
                val searchViewModel: SearchViewModel = viewModel {
                    SearchViewModel(ServiceLocator.songRepository, ServiceLocator.queueRepository)
                }
                val queueViewModel: QueueViewModel = viewModel {
                    QueueViewModel(ServiceLocator.queueRepository)
                }
                val settingsViewModel: SettingsViewModel = viewModel {
                    SettingsViewModel(
                        settingsRepository = ServiceLocator.settingsRepository,
                        songRepository = ServiceLocator.songRepository,
                        scanner = ServiceLocator.libraryScanner,
                        songDao = ServiceLocator.database.songDao(),
                        appContext = ServiceLocator.appContext,
                        engine = ServiceLocator.playerEngine,
                    )
                }

                // 播放期間 FLAG_KEEP_SCREEN_ON（規格書 §8.4）
                val isPlaying by playerViewModel.isPlaying.collectAsStateWithLifecycle()
                KeepScreenOn(isPlaying)

                AppRoot(
                    playerViewModel = playerViewModel,
                    searchViewModel = searchViewModel,
                    queueViewModel = queueViewModel,
                    settingsViewModel = settingsViewModel,
                    displayMode = displayController.mode,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        displayController.start()
    }

    override fun onStop() {
        displayController.stop()
        super.onStop()
    }
}

/** isPlaying 時保持螢幕常亮（規格書 §8.4 播放期間設定 FLAG_KEEP_SCREEN_ON）。 */
@Composable
private fun KeepScreenOn(isPlaying: Boolean) {
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(isPlaying) {
        if (isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { }
    }
}
