package com.hairay.ktv

import android.content.Context
import android.icu.text.Transliterator
import android.net.Uri
import androidx.room.Room
import com.hairay.ktv.data.db.AppDatabase
import com.hairay.ktv.data.index.PinyinIndexer
import com.hairay.ktv.data.repo.QueueRepository
import com.hairay.ktv.data.repo.SettingsRepository
import com.hairay.ktv.data.repo.SongRepository
import com.hairay.ktv.data.scanner.LibraryScanner
import com.hairay.ktv.player.ExoPlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 簡易服務定位器：手寫相依注入（規格書未採 DI 框架，降低建置風險）。
 * 持有 Application-scope Coroutine（掃描、佇列復原；規格書 §8.1 允許，不用 WorkManager）。
 *
 * 鐵則 1：ExoPlayer 實例在此以 Application scope 建立（Application.onCreate 於主執行緒呼叫，
 * ExoPlayer 需主執行緒建立），階段 C 的 Presentation 把 surface 掛到同一個 [playerEngine]。
 */
object ServiceLocator {

    /** Application-scope：SupervisorJob 確保單一任務失敗不取消其他任務。 */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var appContext: Context
        private set

    lateinit var database: AppDatabase
        private set

    lateinit var pinyinIndexer: PinyinIndexer
        private set

    lateinit var libraryScanner: LibraryScanner
        private set

    /** 播放引擎（App scope；onTerminate 時 release）。 */
    lateinit var playerEngine: ExoPlayerEngine
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var songRepository: SongRepository
        private set

    /** 佇列單一真相（App scope；QueueViewModel／PlayerViewModel 都訂閱 state）。 */
    lateinit var queueRepository: QueueRepository
        private set

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext
        this.appContext = appContext
        database = Room.databaseBuilder(appContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
            .build()
        // Android 實作：android.icu 的 Han-Latin 音譯（規格書 §8.2）；單例重複使用
        val transliterator = Transliterator.getInstance("Han-Latin")
        pinyinIndexer = PinyinIndexer(transliterate = { text -> transliterator.transliterate(text) })
        settingsRepository = SettingsRepository(database.settingsDao())
        songRepository = SongRepository(database.songDao(), database.playHistoryDao())
        libraryScanner = LibraryScanner(
            context = appContext,
            songDao = database.songDao(),
            pinyinIndexer = pinyinIndexer,
            // 新歌的聲道結構＝settings 的 defaultAudioMode（規格書 §8.6；預設左聲道=伴唱）
            defaultAudioModeProvider = { settingsRepository.getAudioMode() },
        )
        queueRepository = QueueRepository(
            database = database,
            scope = applicationScope,
            // advance 記帳（playCount+1）後刷新 SongRepository 的快照清單版本，熱門榜才會更新（FR-11）
            onSongStatsChanged = songRepository::bumpVersion,
        )
        // ExoPlayer：主執行緒建立（Application.onCreate 在主執行緒上）；
        // 雙音軌伴唱軌 index 預設 1（第二軌），SettingsViewModel 啟動時以 persisted 值套用
        playerEngine = ExoPlayerEngine(appContext)
    }

    /**
     * 開機背景（規格書 §8.4、§11；在 KtvApplication.onCreate 協程呼叫）：
     * 1. 恢復佇列（DONE 清除、PLAYING → current 從頭暫停態、PENDING 依序，FR-07）；
     * 2. 已設定歌庫資料夾則增量掃描——§11「掃描中斷 → 下次啟動時依 lastModified 續掃」。
     */
    fun startBackgroundTasks() {
        applicationScope.launch {
            queueRepository.restore()
            settingsRepository.getLibraryUri()?.let { uri ->
                libraryScanner.scan(Uri.parse(uri))
            }
        }
    }

    /** App 結束時釋放播放引擎（KtvApplication.onTerminate 呼叫；真機上通常不會被呼叫，屬防禦性清理）。 */
    fun onTerminate() {
        if (initialized) {
            playerEngine.release()
        }
    }
}
