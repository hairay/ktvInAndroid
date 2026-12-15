package com.hairay.ktv.display

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.ui.PlayerView
import com.hairay.ktv.data.queue.PlayerPlaybackState
import com.hairay.ktv.data.queue.QueueState
import com.hairay.ktv.data.repo.QueueRepository
import com.hairay.ktv.data.repo.SongRepository
import com.hairay.ktv.player.ExoPlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 電視畫面（規格書 §9）：**影片（PlayerView 綁 ServiceLocator 的同一個 player）**＋
 * 底部疊層：當前歌名／歌手＋**歌曲接近結束（剩 <30 秒）顯示「下一首」**＋
 * 佇列空時待機畫面（含熱門排行前 5，規格 §9）。
 *
 * 取捨（KDoc）：**疊層用傳統 View 而非 Compose**——Compose 內容在 Presentation 視窗需要手動掛
 * ViewTreeLifecycleOwner／ViewTreeSavedStateRegistryOwner（DialogWindowProvider 細節多、
 * 風險高）；單一資訊疊層用 TextView 垂直排版即可（規格 §9 電視畫面僅影片與歌詞資訊）。
 *
 * 生命週期：影片層在 [onCreate] 掛 player（`presentation.show()` 觸發）；
 * display 消失／切回備援時由 DisplayController 呼叫 [releaseSurface] 解除綁定，不殘留舊 surface；
 * 協程 scope 由 DisplayController 提供（show 後 [startCollecting]、dismiss 時取消）；
 * view 參照在 onCreate 建立，collectors 只在 onCreate 之後啟動。
 */
class TvPresentation(
    outerContext: Context,
    display: Display,
    private val queueRepository: QueueRepository,
    private val songRepository: SongRepository,
    private val engine: ExoPlayerEngine,
) : Presentation(outerContext, display) {

    private var playerView: PlayerView? = null
    private var nowPlayingTitleView: TextView? = null
    private var nowPlayingArtistView: TextView? = null
    private var nextUpView: TextView? = null
    private var standbyTitleView: TextView? = null
    private var hotListView: TextView? = null

    /** 待機畫面的熱門清單只在進入 IDLE 時拉一次（避免每次 state 發射都重查）。 */
    private var standbyHotLoaded = false

    /** DisplayController 提供的收集協程 scope（dismiss 時取消）。 */
    private var collectorScope: CoroutineScope? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val context = context ?: return
        // 影片層：PlayerView 綁 ServiceLocator 的同一個 player（App scope 單例；鐵則 1）
        val video = PlayerView(context).apply {
            useController = false
            player = engine.player
        }
        // 歌名疊層（疊在影片上、貼齊底部，半透明黑底保證可讀）
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(48), dp(24), dp(48), dp(24))
            setBackgroundColor(0x99000000.toInt())
        }
        val title = TextView(context).apply {
            textSize = 40f
            setTextColor(Color.WHITE)
        }
        val artist = TextView(context).apply {
            textSize = 24f
            setTextColor(0xFFB0BEC5.toInt())
            setPadding(0, dp(8), 0, 0)
        }
        val nextUp = TextView(context).apply {
            textSize = 30f
            setTextColor(0xFFF5B041.toInt())
            setPadding(0, dp(28), 0, 0)
        }
        val standbyTitle = TextView(context).apply {
            textSize = 34f
            setTextColor(Color.WHITE)
            text = "待機中 — 熱門排行"
        }
        val hotList = TextView(context).apply {
            textSize = 24f
            setTextColor(0xFFB0BEC5.toInt())
            setPadding(0, dp(16), 0, 0)
        }
        overlay.addView(title)
        overlay.addView(artist)
        overlay.addView(nextUp)
        overlay.addView(standbyTitle)
        overlay.addView(hotList)
        val root = FrameLayout(context).apply {
            addView(
                video,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(
                overlay,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM,
                ),
            )
        }
        setContentView(root)
        playerView = video
        nowPlayingTitleView = title
        nowPlayingArtistView = artist
        nextUpView = nextUp
        standbyTitleView = standbyTitle
        hotListView = hotList
    }

    /** 解除 player 綁定（DisplayController 在 dismiss 前呼叫）：保證模式切換不殘留舊 surface。 */
    fun releaseSurface() {
        playerView?.player = null
        playerView = null
    }

    /** 顯示影片並啟動資料收集（DisplayController 在 show() 之後呼叫）。 */
    fun startCollecting(scope: CoroutineScope) {
        collectorScope = scope
        scope.launch {
            queueRepository.state.collect { state -> render(state) }
        }
        scope.launch {
            // 規格 §9：歌曲接近結束時顯示「下一首」提示，每秒輪詢播放位置
            while (true) {
                renderNextUp(queueRepository.state.value)
                delay(NEXT_UP_POLL_INTERVAL_MS)
            }
        }
    }

    /** QueueState → 畫面：IDLE 待機（熱門前 5），其餘顯示當前歌名／歌手（規格 §9）。 */
    private fun render(state: QueueState) {
        val current = state.current
        if (current == null || state.playerState == PlayerPlaybackState.IDLE) {
            showStandby()
        } else {
            standbyHotLoaded = false
            showNowPlaying(current)
        }
    }

    /** 當前播放資訊（規格 §9 電視畫面：影片＋歌名；下一首提示由每秒輪詢更新）。 */
    private fun showNowPlaying(current: com.hairay.ktv.data.queue.QueueEntry) {
        standbyTitleView?.visibility = android.view.View.GONE
        hotListView?.visibility = android.view.View.GONE
        nowPlayingTitleView?.visibility = android.view.View.VISIBLE
        nowPlayingArtistView?.visibility = android.view.View.VISIBLE
        nowPlayingTitleView?.text = current.song.title
        nowPlayingArtistView?.text = current.song.artist
    }

    /** 剩餘時間 < 30 秒且有待播 → 顯示「下一首：…」（規格 §9；每秒輪詢 player 位置）。 */
    private fun renderNextUp(state: QueueState) {
        val duration = engine.durationMs()
        val remaining = if (duration > 0) duration - engine.currentPositionMs() else Long.MAX_VALUE
        val nearEnd = remaining in 1 until NEXT_UP_WINDOW_MS
        val next = state.pending.firstOrNull()?.song
        nextUpView?.text = if (nearEnd && next != null) "下一首：${next.title}" else ""
    }

    private fun showStandby() {
        nowPlayingTitleView?.visibility = android.view.View.GONE
        nowPlayingArtistView?.visibility = android.view.View.GONE
        nextUpView?.text = ""
        standbyTitleView?.visibility = android.view.View.VISIBLE
        hotListView?.visibility = android.view.View.VISIBLE
        if (standbyHotLoaded) return
        standbyHotLoaded = true
        collectorScope?.launch { refreshHotList() }
    }

    /**
     * 拉取熱門排行前 [HOT_LIST_COUNT] 更新待機清單。
     * 由呼叫端（DisplayController 的 scope）在主執行緒協程內呼叫。
     */
    suspend fun refreshHotList() {
        val songs = songRepository.hotSnapshot(HOT_LIST_COUNT)
        hotListView?.text = songs
            .mapIndexed { index, song -> "${index + 1}. ${song.title}（${song.artist}）" }
            .joinToString("\n")
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        /** 「下一首」提示視窗：剩餘 < 30 秒（規格書 §9）。 */
        const val NEXT_UP_WINDOW_MS = 30_000L

        /** 位置輪詢間隔。 */
        const val NEXT_UP_POLL_INTERVAL_MS = 1_000L

        /** 待機畫面熱門排行筆數（規格書 §9：目前最熱門的歌曲）。 */
        const val HOT_LIST_COUNT = 5
    }
}
