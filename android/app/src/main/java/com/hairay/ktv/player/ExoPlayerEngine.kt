package com.hairay.ktv.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.domain.PlayerEngine
import com.hairay.ktv.domain.PlayerEvent
import com.hairay.ktv.domain.VocalPreference
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicReference

/**
 * 本機播放引擎（Media3 ExoPlayer，規格書 §10 PlayerEngine 實作；階段 C 完整化音軌／聲道）。
 *
 * 鐵則：實例由 ServiceLocator 持有（Application scope、主執行緒建立）；
 * [player] 供雙螢幕 Presentation 與備援模式 PlayerView 綁定同一個 player。
 *
 * 佇列接續設計：[load] 以兩個 MediaItem 的 playlist 達成下一首預載（§8.4）；
 * 第一首自然播畢時 ExoPlayer 自動接到預載的第二首，以 `MEDIA_ITEM_TRANSITION_REASON_AUTO`
 * 視同播畢（Ended），由 PlayerViewModel advance 佇列後重載。自然播畢的 advance 其實是把
 * 正在播放的預載項升為 current——[load] 以 URI 比對偵測此情境，**不重載**（播放位置天然保留，
 * 無縫接續），只同步第二項；真正的換歌才整批 replaceMediaItems。
 * 殘餘極窄競態（advance 寫 DB 與 Ended 之間使用者手動改佇列）可接受，KDoc/README 已記錄。
 *
 * 音軌與聲道（規格書 §8.6）：
 * - 檔案結構（[AudioMode]，來自 song.audioMode；setAudioMode 可手動覆寫且僅對當前歌有效）
 *   × 使用者選擇（[VocalPreference]）→ [resolveAudioRouting] 純函式決定路由：
 *   PASSTHROUGH／[ChannelCopyAudioProcessor] 聲道複製／DUAL_TRACK 的
 *   [TrackSelectionOverride] 選軌。
 * - 每個 MediaItem 以 tag 帶 song.audioMode（文件化擴充，供除錯與階段 D 檢視）；
 *   引擎另以 currentFileMode/nextFileMode 追蹤兩個項目的結構，onMediaItemTransition(AUTO) 接手並
 *   onTracksChanged（prepare 後軌道資訊就緒）時（重）套用 routing。
 * - DUAL_TRACK 的「哪軌是伴唱」以 [dualTrackBackingIndex]（0 起算，預設 1＝第二軌）決定，
 *   來自 settings key `dualTrackBackingIndex`（假設第二軌是伴唱，設定頁可改）；
 *   檔案只有單音軌時自動退化為 stereo 直通（README 已知限制）。
 */
class ExoPlayerEngine(
    context: Context,
    /** 雙音軌檔案的伴唱軌 index（0 起算；預設 1＝第二軌）。設定頁可改後經 [setDualTrackBackingIndex] 更新。 */
    private var dualTrackBackingIndex: Int = DEFAULT_DUAL_TRACK_BACKING_INDEX,
) : PlayerEngine {

    override val supportsKeyShift: Boolean = true

    /** 原唱／伴唱切換：階段 C 起支援（聲道複製＋雙音軌選軌），UI 顯示控制項。 */
    override val supportsAudioMode: Boolean = true

    /** 聲道複製狀態（音訊執行緒讀取；PASSTHROUGH／TRACK_SELECT 時 null）。 */
    private val copyChannel = AtomicReference<CopyChannel?>(null)

    private val channelCopyProcessor = ChannelCopyAudioProcessor { copyChannel.get() }

    private val exoPlayer: Player = ExoPlayer.Builder(
        context.applicationContext,
        KtvRenderersFactory(context.applicationContext, channelCopyProcessor),
    ).build()

    init {
        // audio focus（§8.6；B 輪 reviewer 建議）：家用單機取得媒體焦點，避免被通知音蓋過
        exoPlayer.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
    }

    /** 階段 C：雙螢幕 Presentation 與備援模式 PlayerView 綁同一個 player（App scope 單例）。 */
    val player: Player get() = exoPlayer

    /** 使用者人聲偏好（伴唱為預設，家用 KTV 慣例）。 */
    private var vocalPreference: VocalPreference = VocalPreference.BACKING

    /** index0（目前播放）項的檔案音訊結構；load() 帶入 song.audioMode，setAudioMode 可手動覆寫。 */
    private var currentFileMode: AudioMode? = null

    /** index1（預載 next）項的檔案音訊結構。 */
    private var nextFileMode: AudioMode? = null

    /**
     * 播放器事件流：callbackFlow ＋ Player.Listener（規格書 §10）。
     * flow 完結（collector 取消）時移除 listener；PlayerViewModel 是唯一 collector。
     */
    override val events: Flow<PlayerEvent> = callbackFlow {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> trySend(PlayerEvent.Ready)
                    Player.STATE_ENDED -> trySend(PlayerEvent.Ended)
                    else -> Unit
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // 自然播畢自動接到預載的下一首：檔案結構接手並重新套用 routing（§8.6），
                // 並視同目前這首播畢（見類別 KDoc 的佇列接續設計）
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    currentFileMode = nextFileMode
                    nextFileMode = null
                    applyRouting()
                    trySend(PlayerEvent.Ended)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // DUAL_TRACK 需要 TrackGroup（prepare 後才可知）：軌道資訊就緒後（重）套用 routing
                applyRouting()
            }

            override fun onPlayerError(error: PlaybackException) {
                // 規格書 §11：載入或解碼失敗 → 分流處理（errorCodeName 如 ERROR_CODE_IO_FILE_NOT_FOUND）
                trySend(PlayerEvent.Failed(error.errorCodeName))
            }
        }
        exoPlayer.addListener(listener)
        awaitClose { exoPlayer.removeListener(listener) }
    }

    /**
     * 載入目前這首與下一首（規格書 §8.4 預載）。
     * 自然播畢 advance 後 current 與正在播放的預載項相同（URI 比對成立）：不重載、保留播放位置，
     * 只同步第二項；其餘情境以 replaceMediaItems 整批換血（穩定 API）＋prepare。
     * LOCAL 歌曲必有 uri；資料異常導致無項目時不做任何事。
     */
    override fun load(current: Song, next: Song?) {
        currentFileMode = current.audioMode
        nextFileMode = next?.audioMode
        val items = buildList {
            current.uri?.let { add(mediaItem(it, current.audioMode)) }
            next?.uri?.let { add(mediaItem(it, next.audioMode)) }
        }
        if (items.isEmpty()) return
        val playingUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
        if (playingUri != null && current.uri != null && playingUri == current.uri) {
            // 無縫切歌：正在播放的就是新的 current（自然播畢 advance），保留播放位置
            setNextMediaItem(next?.uri, next?.audioMode)
            applyRouting()
            return
        }
        exoPlayer.replaceMediaItems(0, exoPlayer.mediaItemCount, items)
        exoPlayer.prepare()
        applyRouting()
    }

    /**
     * 只更新 playlist 第二項（預載的 next），不重播當前歌：佇列待播首位變動時由 PlayerViewModel
     * 呼叫（§8.4「佇列變動時同步更新」）。remove/addMediaItem 為穩定 API，對播放中的 index 0 零影響。
     * @param uri 新的下一首檔案 URI；null 表示移除預載項（待播清空）
     * @param fileMode 新的下一首檔案音訊結構（AUTO transition 接手 routing 用）
     */
    fun setNextMediaItem(uri: String?, fileMode: AudioMode?) {
        nextFileMode = fileMode
        if (exoPlayer.mediaItemCount > 1) {
            exoPlayer.removeMediaItem(1)
        }
        if (uri != null) {
            exoPlayer.addMediaItem(1, mediaItem(uri, fileMode ?: AudioMode.LEFT_IS_BACKING))
        }
    }

    /** 目前播放位置（ms；無媒體時為 0）。TvPresentation 的「下一首」提示輪詢用。 */
    fun currentPositionMs(): Long = exoPlayer.currentPosition

    /** 目前媒體長度（ms；未知時為 `C.TIME_UNSET`）。TvPresentation 的「下一首」提示輪詢用。 */
    fun durationMs(): Long = exoPlayer.duration

    override fun play() {
        exoPlayer.play()
    }

    override fun pause() {
        exoPlayer.pause()
    }

    override fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs)
    }

    /** 升降 Key（規格書 §8.6）：速度固定 1.0，音高倍率 2^(n/12)；半音數夾限 -6..+6。 */
    override fun setKeyShift(semitones: Int) {
        val clamped = clampKeyShift(semitones)
        exoPlayer.playbackParameters = PlaybackParameters(
            /* speed = */ 1f,
            /* pitch = */ semitonesToPitch(clamped),
        )
    }

    /**
     * 檔案音訊結構手動覆寫（規格書 §10）：僅對目前這首歌有效——下一首由 load() 帶入
     * song.audioMode（點歌時的歌單資料才是長期真相）。實際路由由 [applyRouting] 重算。
     */
    override fun setAudioMode(mode: AudioMode) {
        currentFileMode = mode
        applyRouting()
    }

    /** 使用者人聲偏好（規格書 §10 之外的必要擴充，見 PlayerEngine KDoc）：重算並套用路由。 */
    override fun setVocalPreference(pref: VocalPreference) {
        vocalPreference = pref
        applyRouting()
    }

    /** 設定頁：雙音軌檔案的伴唱軌 index（0 起算）變更後重算並套用路由。 */
    fun setDualTrackBackingIndex(index: Int) {
        if (index == dualTrackBackingIndex) return
        dualTrackBackingIndex = index
        applyRouting()
    }

    /** 依目前檔案結構＋使用者偏好重算 routing 並套用（copy processor ＋ track selection）。 */
    private fun applyRouting() {
        val mode = currentFileMode ?: return
        when (val routing = resolveAudioRouting(mode, vocalPreference, dualTrackBackingIndex)) {
            is AudioRouting.Passthrough -> {
                copyChannel.set(null)
                clearAudioTrackOverride()
            }

            is AudioRouting.ChannelCopy -> {
                copyChannel.set(routing.channel)
                clearAudioTrackOverride()
            }

            is AudioRouting.TrackSelect -> {
                copyChannel.set(null)
                applyTrackSelection(routing.trackIndex)
            }
        }
    }

    /**
     * DUAL_TRACK 選軌：從 currentTracks 找 audio group，以 TrackSelectionOverride 指定伴唱軌。
     * 單音軌檔案（group.length <= 1）或尚無軌道資訊時退化為 stereo（README 已知限制）。
     */
    private fun applyTrackSelection(backingIndex: Int) {
        val audioGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audioGroups.isEmpty()) return
        val group = audioGroups.first()
        val trackCount = group.mediaTrackGroup.length
        if (trackCount <= 1) {
            clearAudioTrackOverride()
            return
        }
        val index = backingIndex.coerceIn(0, trackCount - 1)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    private fun clearAudioTrackOverride() {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
    }

    /** MediaItem 以 tag 帶檔案音訊結構（文件化擴充，見類別 KDoc）。 */
    private fun mediaItem(uri: String, fileMode: AudioMode): MediaItem =
        MediaItem.Builder()
            .setUri(uri)
            .setTag(fileMode.name)
            .build()

    /** 播放音量（0..1），供 UI 音量滑桿。 */
    fun setVolume(volume: Float) {
        exoPlayer.volume = volume.coerceIn(0f, 1f)
    }

    override fun release() {
        exoPlayer.release()
    }
}
