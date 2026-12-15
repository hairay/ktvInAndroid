package com.hairay.ktv

import android.app.Application

/**
 * App 進入點：初始化 ServiceLocator（資料庫、掃描器、播放引擎、三個 Repository）。
 * 佇列復原（QueueRepository.restore）在 onCreate 的 Application-scope 協程呼叫（規格書 §8.4、FR-07）。
 */
class KtvApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        // 開機復原：DONE 清除、PLAYING → current（從頭暫停態）、PENDING 依序（規格書 §8.4、FR-07）
        ServiceLocator.startBackgroundTasks()
    }

    override fun onTerminate() {
        // 防禦性清理：真機上 onTerminate 通常不會被呼叫（文件化行為），僅在可運行的環境下釋放引擎
        ServiceLocator.onTerminate()
        super.onTerminate()
    }
}
