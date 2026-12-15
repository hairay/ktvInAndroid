package com.hairay.ktv.domain

import com.hairay.ktv.data.db.Song
import kotlinx.coroutines.flow.Flow

/**
 * 播放器抽象介面：本機以 ExoPlayer 實作、線上以 WebView 實作（規格書 §10）。
 * UI 依 [supportsKeyShift] 與 [supportsAudioMode] 決定是否顯示對應控制項；
 * 佇列只依賴此介面，不需要知道歌曲來源。
 */
interface PlayerEngine {
    /** 是否支援升降 Key（線上歌曲不支援，規格書 §8.7）。 */
    val supportsKeyShift: Boolean

    /** 是否支援原唱／伴唱切換（線上歌曲不支援，規格書 §8.7）。 */
    val supportsAudioMode: Boolean

    /** 播放器事件流。 */
    val events: Flow<PlayerEvent>

    /** 載入目前這首與下一首（預載下一首以達成快速切歌，規格書 §8.4）。 */
    fun load(current: Song, next: Song?)

    fun play()

    fun pause()

    fun seekTo(positionMs: Long)

    /** 半音調整（規格書 §8.6：速度維持 1.0，音高倍率 = 2^(n/12)）。 */
    fun setKeyShift(semitones: Int)

    /** 檔案音訊結構（規格書 §10；階段 C 完整實作：聲道複製與雙音軌切換）。 */
    fun setAudioMode(mode: AudioMode)

    /**
     * 人聲偏好（規格書 §10 之外的必要擴充）：與 [setAudioMode]（檔案結構）分離，
     * 實際播放取決於兩者的組合（見 player/AudioRouting.kt 的 resolveAudioRouting）。
     */
    fun setVocalPreference(pref: VocalPreference)

    fun release()
}
