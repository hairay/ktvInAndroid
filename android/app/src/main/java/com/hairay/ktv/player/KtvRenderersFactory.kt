package com.hairay.ktv.player

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * 掛上聲道複製 AudioProcessor 的 RenderersFactory（規格書 §8.6）。
 *
 * media3 1.4.1 API 查證（原始碼逐行核對）：
 * - `DefaultRenderersFactory.buildAudioSink(Context, enableFloatOutput, enableAudioTrackPlaybackParams)`
 *   為三參數（此版本尚無 offload 參數），預設實作即以 DefaultAudioSink.Builder(context) 建構；
 * - `DefaultAudioSink.Builder(Context).setAudioProcessors(AudioProcessor[])` 可插入自訂 processor。
 */
class KtvRenderersFactory(
    context: Context,
    private val channelCopyProcessor: AudioProcessor,
) : DefaultRenderersFactory(context) {

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(channelCopyProcessor))
            .build()
}
