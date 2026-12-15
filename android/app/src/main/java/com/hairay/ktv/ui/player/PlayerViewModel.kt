package com.hairay.ktv.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hairay.ktv.data.queue.PlayerPlaybackState
import com.hairay.ktv.data.queue.QueueState
import com.hairay.ktv.data.repo.QueueRepository
import com.hairay.ktv.data.repo.SettingsRepository
import com.hairay.ktv.domain.PlayerEvent
import com.hairay.ktv.domain.VocalPreference
import com.hairay.ktv.player.ExoPlayerEngine
import com.hairay.ktv.player.MAX_KEY_SHIFT
import com.hairay.ktv.player.MIN_KEY_SHIFT
import com.hairay.ktv.player.PlaybackFailureKind
import com.hairay.ktv.player.classifyPlaybackFailure
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 播放控制（規格書 §8.4：切歌、重唱、暫停由 ViewModel 統一處理，UI 只送指令）。
 *
 * 持有 App scope 的播放引擎引用（鐵則 1：ExoPlayer 實例在 ServiceLocator，階段 C 的
 * Presentation 掛 surface 用同一個 player），狀態以 StateFlow 發布。
 * 註：依賴具體 ExoPlayerEngine 而非 PlayerEngine 介面，因為 UI 需要介面未涵蓋的 setVolume；
 * 階段 C 引入線上引擎時再抽象。
 */
class PlayerViewModel(
    private val engine: ExoPlayerEngine,
    private val queueRepository: QueueRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    /** 佇列狀態（單一真相在 QueueRepository，鐵則 2）。 */
    val queueState: StateFlow<QueueState> = queueRepository.state

    /** 是否播放中：供 MainActivity 控制 FLAG_KEEP_SCREEN_ON（規格書 §8.4）。 */
    val isPlaying: StateFlow<Boolean> = queueRepository.state
        .map { it.playerState == PlayerPlaybackState.PLAYING }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 升降 Key 目前半音數（顯示如 +2；引擎夾限 -6..+6，規格書 §8.6）。 */
    private val _keyShift = MutableStateFlow(0)
    val keyShift: StateFlow<Int> = _keyShift.asStateFlow()

    /** 目前音量（0..1；啟動時套用 settings 的預設音量）。 */
    private val _volume = MutableStateFlow(DEFAULT_VOLUME)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    /** 是否支援原唱／伴唱切換（階段 C 起為 true：聲道複製＋雙音軌選軌）。 */
    val supportsAudioMode: Boolean get() = engine.supportsAudioMode

    /** 使用者人聲偏好（伴唱為預設，家用 KTV 慣例；規格書 §9 控制列僅此兩個選項）。 */
    private val _vocalPreference = MutableStateFlow(VocalPreference.BACKING)
    val vocalPreference: StateFlow<VocalPreference> = _vocalPreference.asStateFlow()

    /** 切換原唱／伴唱（FR-09）：引擎以檔案結構×偏好重算路由（規格書 §8.6）。 */
    fun setVocalPreference(pref: VocalPreference) {
        _vocalPreference.value = pref
        engine.setVocalPreference(pref)
    }

    /** 是否支援升降 Key。 */
    val supportsKeyShift: Boolean get() = engine.supportsKeyShift

    /** 一次性 UI 訊息（Snackbar）。 */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 目前載入到引擎的歌（song.id）；null 表示未載入。 */
    private var loadedSongId: Long? = null

    /** 目前預載到 playlist 第二項的歌（song.id）；供 current 未變時只同步 next、不重播當前歌（§8.4）。 */
    private var loadedNextSongId: Long? = null

    /** 防呆：播畢事件處理中，避免預載 playlist 的重複 Ended（AUTO transition ＋ STATE_ENDED）連跳兩首。 */
    private var endedHandled = false

    init {
        viewModelScope.launch {
            val defaultVolume = settingsRepository.getDefaultVolume()
            _volume.value = defaultVolume
            engine.setVolume(defaultVolume)
        }
        viewModelScope.launch {
            engine.events.collect { event -> handleEngineEvent(event) }
        }
        viewModelScope.launch {
            queueRepository.state.collect { state -> syncWithQueue(state) }
        }
    }

    /** 播放／暫停（FR-06）：IDLE 且有待播時按播放 = 從第一個待播開始。 */
    fun playPause() {
        val state = queueState.value
        when {
            state.current == null && state.pending.isNotEmpty() ->
                viewModelScope.launch { queueRepository.advance() }

            state.playerState == PlayerPlaybackState.PLAYING -> {
                engine.pause()
                queueRepository.setPlayerState(PlayerPlaybackState.PAUSED)
            }

            state.current != null -> {
                engine.play()
                queueRepository.setPlayerState(PlayerPlaybackState.PLAYING)
            }
        }
    }

    /** 切歌（FR-06）：目前播放記入歷史，接續待播第一位。 */
    fun next() {
        viewModelScope.launch { queueRepository.advance() }
    }

    /** 重唱（FR-06）：從頭播放目前這首。 */
    fun replay() {
        if (queueState.value.current == null) return
        engine.seekTo(0)
        engine.play()
        queueRepository.setPlayerState(PlayerPlaybackState.PLAYING)
    }

    fun setVolume(value: Float) {
        val volume = value.coerceIn(0f, 1f)
        _volume.value = volume
        engine.setVolume(volume)
    }

    /** 升 Key（+1 半音）。 */
    fun increaseKey() = changeKeyTo(_keyShift.value + 1)

    /** 降 Key（−1 半音）。 */
    fun decreaseKey() = changeKeyTo(_keyShift.value - 1)

    /** Key 歸零。 */
    fun resetKey() = changeKeyTo(0)

    private fun changeKeyTo(value: Int) {
        val clamped = value.coerceIn(MIN_KEY_SHIFT, MAX_KEY_SHIFT)
        if (clamped == _keyShift.value) return
        _keyShift.value = clamped
        engine.setKeyShift(clamped)
    }

    private fun handleEngineEvent(event: PlayerEvent) {
        when (event) {
            PlayerEvent.Ready -> Unit
            PlayerEvent.Ended -> onEnded()
            is PlayerEvent.Failed -> onFailed(event)
        }
    }

    /** 播畢（§8.4）：目前播放 → 歷史，自動接續下一首；佇列空 → IDLE。 */
    private fun onEnded() {
        if (loadedSongId == null || endedHandled) return
        endedHandled = true
        queueRepository.setPlayerState(PlayerPlaybackState.ENDED)
        viewModelScope.launch { queueRepository.advance() }
    }

    /** 播放失敗（規格書 §11 分流）：IO 類標記遺失並移出；解碼類只跳過並提示轉檔；兩者皆播下一首。 */
    private fun onFailed(event: PlayerEvent.Failed) {
        val currentId = loadedSongId ?: return
        val title = queueState.value.current?.song?.title.orEmpty()
        viewModelScope.launch {
            when (classifyPlaybackFailure(event.reason)) {
                PlaybackFailureKind.MARK_MISSING -> {
                    messages.emit("檔案無法讀取「$title」，已跳過並標記為遺失")
                    queueRepository.skipMissing(currentId)
                }

                PlaybackFailureKind.SKIP_ONLY -> {
                    messages.emit("「$title」影片無法解碼，已跳過；建議轉檔為 H.264+AAC 的 MP4")
                    queueRepository.skip(currentId)
                }
            }
        }
    }

    /**
     * current 變動 → 依佇列狀態載入「目前＋下一首」（§8.4 預載）；
     * 佇列播放狀態為 PLAYING 就自動播（點歌／切歌／接續），否則暫停（含開機復原的從頭暫停態）。
     * current 未變而待播首位變動（點歌／插播／刪除／拖曳）→ 只同步 playlist 第二項
     * （[ExoPlayerEngine.setNextMediaItem]，不重播當前歌），否則播畢會先接到過期的 next。
     */
    private fun syncWithQueue(state: QueueState) {
        val current = state.current
        val nextSong = state.pending.firstOrNull()?.song
        val currentId = current?.song?.id
        val nextId = nextSong?.id
        if (currentId == loadedSongId) {
            // current 未變：只同步預載的 next（§8.4：佇列變動時同步更新）
            if (current != null && nextId != loadedNextSongId) {
                loadedNextSongId = nextId
                engine.setNextMediaItem(nextSong?.uri, nextSong?.audioMode)
            }
            return
        }
        loadedSongId = currentId
        loadedNextSongId = nextId
        endedHandled = false
        if (current == null) {
            engine.pause()
            return
        }
        engine.load(current.song, nextSong)
        if (state.playerState == PlayerPlaybackState.PLAYING) {
            engine.play()
        } else {
            engine.pause()
        }
    }

    private companion object {
        const val DEFAULT_VOLUME = 1f
    }
}
