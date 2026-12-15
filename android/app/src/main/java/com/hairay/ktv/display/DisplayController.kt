package com.hairay.ktv.display

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import com.hairay.ktv.data.repo.QueueRepository
import com.hairay.ktv.data.repo.SongRepository
import com.hairay.ktv.player.ExoPlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 顯示模式（規格書 §8.5）：有可用外接螢幕 → EXTERNAL；否則備援模式 FALLBACK。 */
enum class DisplayMode { EXTERNAL, FALLBACK }

/**
 * 外接螢幕／備援模式管理（規格書 §8.5、FR-08；Activity scope，由 MainActivity 持有）。
 *
 * - 以 `DisplayManager.getDisplays(DISPLAY_CATEGORY_PRESENTATION)` 探測外接螢幕：空 → FALLBACK；
 * - `DisplayManager.DisplayListener` 監聽連接／中斷 → 自動切換模式（StateFlow 發布）；
 * - Presentation 在 display 消失時 dismiss（try-catch：顯示可能已失效）。
 *
 * 生命週期鐵則：**Presentation 必須用 Activity context 建立**（Dialog 家族不能持有
 * application context）。MainActivity 重建時 controller 重建、Presentation 重掛——
 * player 在 App scope（ServiceLocator），播放位置天然保留。
 */
class DisplayController(
    private val activity: Activity,
    private val queueRepository: QueueRepository,
    private val songRepository: SongRepository,
    private val engine: ExoPlayerEngine,
) {

    private val _mode = MutableStateFlow(DisplayMode.FALLBACK)

    /** 目前顯示模式（AppRoot 依此切換版面；設定頁顯示現況）。 */
    val mode: StateFlow<DisplayMode> = _mode.asStateFlow()

    /** Presentation 內部協程（收集 QueueState／輪詢播放位置）；stop 時取消、start 時重建。 */
    private var presentationScope: CoroutineScope = newPresentationScope()

    private val displayManager =
        activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refresh()
        override fun onDisplayRemoved(displayId: Int) = refresh()
        override fun onDisplayChanged(displayId: Int) = Unit
    }

    private var presentation: TvPresentation? = null

    /** 每次 start 建立新的 Presentation 協程 scope（舊的在 stop 已取消）。 */
    private fun newPresentationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 註冊螢幕事件監聽並做初次探測；onStart 呼叫（主執行緒）。 */
    fun start() {
        // stop()（上一次 onStop）已 cancel 舊 scope：按 home 再回來（onStop→onStart 無重建）時
        // 必須重建，否則 startCollecting 在已死的 scope 上 launch 是 no-op（電視畫面永久凍結）
        presentationScope = newPresentationScope()
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        refresh()
    }

    /** 解除監聽、dismiss Presentation 並取消內部協程；onStop 呼叫。 */
    fun stop() {
        displayManager.unregisterDisplayListener(displayListener)
        dismissPresentation()
        presentationScope.cancel()
    }

    /** 依目前外接螢幕狀態切換模式（§8.5：連接或中斷時自動切換，播放位置保留）。 */
    private fun refresh() {
        val presentationDisplay = displayManager
            .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull()
        if (presentationDisplay == null) {
            dismissPresentation()
            _mode.value = DisplayMode.FALLBACK
        } else {
            _mode.value = DisplayMode.EXTERNAL
            showPresentation(presentationDisplay)
        }
    }

    private fun showPresentation(display: Display) {
        dismissPresentation()
        try {
            // Presentation 是 Dialog 家族：必須以 Activity context 建立（application context 會丟例外）
            val presentation = TvPresentation(activity, display, queueRepository, songRepository, engine)
            presentation.show()
            presentation.startCollecting(presentationScope)
            this.presentation = presentation
        } catch (e: Exception) {
            // display 可能剛被移除或暫時失效（§11）：不讓 App 當機，退回備援模式
            presentation = null
            _mode.value = DisplayMode.FALLBACK
        }
    }

    private fun dismissPresentation() {
        presentation?.let { existing ->
            // 先解 player 綁定再 dismiss：保證模式切換不殘留舊 surface（TvPresentation.releaseSurface）
            try {
                existing.releaseSurface()
            } catch (e: Exception) {
                // view 可能已隨 display 失效：忽略
            }
            try {
                existing.dismiss()
            } catch (e: Exception) {
                // display 已移除，window token 失效時 dismiss 可能丟例外：忽略即可
            }
        }
        presentation = null
    }
}
