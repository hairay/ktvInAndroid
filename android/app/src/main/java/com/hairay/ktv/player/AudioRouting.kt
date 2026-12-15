package com.hairay.ktv.player

import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.domain.VocalPreference

/** 雙音軌檔案的伴唱軌預設 index（0 起算；假設第二軌是伴唱，設定頁可改，規格書 §8.6）。 */
const val DEFAULT_DUAL_TRACK_BACKING_INDEX = 1

/** 音訊路由決策（純資料；由 [resolveAudioRouting] 產生、ExoPlayerEngine 套用）。 */
sealed interface AudioRouting {
    /** 不處理：原樣輸出（含 DUAL_TRACK 退化為單音軌時的 stereo 直通）。 */
    data object Passthrough : AudioRouting

    /** 把指定聲道複製到雙聲道（家用 KTV 慣例：左聲道=伴唱、右聲道=原唱，規格書 §8.6）。 */
    data class ChannelCopy(val channel: CopyChannel) : AudioRouting

    /** 雙音軌檔案：以 TrackSelectionOverride 選出指定軌（0 起算）。 */
    data class TrackSelect(val trackIndex: Int) : AudioRouting
}

/**
 * 檔案結構（[AudioMode]）× 使用者選擇（[VocalPreference]）→ 播放路由（規格書 §8.6）。
 * 頂層純函式，全組合 JVM 可測試；單音軌的 DUAL_TRACK 退化判斷在引擎套用端做
 * （純函式拿不到 currentTracks）。
 * 雙音軌語意：伴唱＝[dualTrackBackingIndex] 那軌（0 起算，settings 可改），原唱＝另一軌；
 * 負 index 在此夾限為 0，上界由引擎的 trackCount 夾限兜底。
 */
fun resolveAudioRouting(
    fileMode: AudioMode,
    preference: VocalPreference,
    dualTrackBackingIndex: Int = DEFAULT_DUAL_TRACK_BACKING_INDEX,
): AudioRouting = when (fileMode) {
    AudioMode.STEREO -> AudioRouting.Passthrough

    // 左聲道=伴唱、右聲道=原唱：聽伴唱複製左聲道、聽原唱複製右聲道
    AudioMode.LEFT_IS_BACKING -> AudioRouting.ChannelCopy(
        if (preference == VocalPreference.BACKING) CopyChannel.LEFT else CopyChannel.RIGHT,
    )

    // 右聲道=伴唱、左聲道=原唱（對稱）
    AudioMode.RIGHT_IS_BACKING -> AudioRouting.ChannelCopy(
        if (preference == VocalPreference.BACKING) CopyChannel.RIGHT else CopyChannel.LEFT,
    )

    AudioMode.DUAL_TRACK -> {
        val backing = dualTrackBackingIndex.coerceAtLeast(0)
        AudioRouting.TrackSelect(
            if (preference == VocalPreference.BACKING) {
                backing
            } else {
                // 原唱＝非伴唱那軌（兩軌互換；上界由引擎的 trackCount 夾限兜底）
                if (backing == 0) 1 else 0
            },
        )
    }
}
