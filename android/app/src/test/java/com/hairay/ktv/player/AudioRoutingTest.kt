package com.hairay.ktv.player

import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.domain.VocalPreference
import org.junit.Assert.assertEquals
import org.junit.Test

/** 音訊路由測試（規格書 §8.6）：AudioMode×VocalPreference 全組合＋雙音軌 index 處理。 */
class AudioRoutingTest {

    @Test
    fun `立體聲檔案不管偏好都直通`() {
        assertEquals(
            AudioRouting.Passthrough,
            resolveAudioRouting(AudioMode.STEREO, VocalPreference.BACKING),
        )
        assertEquals(
            AudioRouting.Passthrough,
            resolveAudioRouting(AudioMode.STEREO, VocalPreference.ORIGINAL),
        )
    }

    @Test
    fun `左聲道為伴唱－聽伴唱複製左聲道`() {
        assertEquals(
            AudioRouting.ChannelCopy(CopyChannel.LEFT),
            resolveAudioRouting(AudioMode.LEFT_IS_BACKING, VocalPreference.BACKING),
        )
    }

    @Test
    fun `左聲道為伴唱－聽原唱複製右聲道`() {
        assertEquals(
            AudioRouting.ChannelCopy(CopyChannel.RIGHT),
            resolveAudioRouting(AudioMode.LEFT_IS_BACKING, VocalPreference.ORIGINAL),
        )
    }

    @Test
    fun `右聲道為伴唱－聽伴唱複製右聲道`() {
        assertEquals(
            AudioRouting.ChannelCopy(CopyChannel.RIGHT),
            resolveAudioRouting(AudioMode.RIGHT_IS_BACKING, VocalPreference.BACKING),
        )
    }

    @Test
    fun `右聲道為伴唱－聽原唱複製左聲道`() {
        assertEquals(
            AudioRouting.ChannelCopy(CopyChannel.LEFT),
            resolveAudioRouting(AudioMode.RIGHT_IS_BACKING, VocalPreference.ORIGINAL),
        )
    }

    @Test
    fun `雙音軌－聽伴唱選設定指定的伴唱軌`() {
        assertEquals(
            AudioRouting.TrackSelect(1),
            resolveAudioRouting(AudioMode.DUAL_TRACK, VocalPreference.BACKING),
        )
    }

    @Test
    fun `雙音軌－聽原唱選非伴唱軌`() {
        // 伴唱軌預設第二軌（index 1）→ 原唱是第一軌（index 0）
        assertEquals(
            AudioRouting.TrackSelect(0),
            resolveAudioRouting(AudioMode.DUAL_TRACK, VocalPreference.ORIGINAL),
        )
    }

    @Test
    fun `雙音軌－伴唱軌 index 來自設定`() {
        assertEquals(
            AudioRouting.TrackSelect(0),
            resolveAudioRouting(AudioMode.DUAL_TRACK, VocalPreference.BACKING, dualTrackBackingIndex = 0),
        )
    }

    @Test
    fun `雙音軌－伴唱軌為第一軌時原唱選第二軌`() {
        assertEquals(
            AudioRouting.TrackSelect(1),
            resolveAudioRouting(AudioMode.DUAL_TRACK, VocalPreference.ORIGINAL, dualTrackBackingIndex = 0),
        )
    }

    @Test
    fun `雙音軌－非法負 index 夾限為 0`() {
        assertEquals(
            AudioRouting.TrackSelect(0),
            resolveAudioRouting(AudioMode.DUAL_TRACK, VocalPreference.BACKING, dualTrackBackingIndex = -3),
        )
    }
}
