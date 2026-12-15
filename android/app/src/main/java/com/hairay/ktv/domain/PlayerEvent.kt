package com.hairay.ktv.domain

/** 播放器事件。依規格書 §10 實作；data object 與草案的 object 語意等價（Kotlin 2.0 較佳實踐）。 */
sealed interface PlayerEvent {
    /** 媒體載入完成、可播放。 */
    data object Ready : PlayerEvent

    /** 播放完畢（ViewModel 依此自動接續下一首，規格書 §8.4）。 */
    data object Ended : PlayerEvent

    /** 載入或解碼失敗（規格書 §11：跳過並提示轉檔）。 */
    data class Failed(val reason: String) : PlayerEvent
}
