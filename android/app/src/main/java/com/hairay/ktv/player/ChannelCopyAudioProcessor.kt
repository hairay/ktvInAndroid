package com.hairay.ktv.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

/**
 * 聲道複製 AudioProcessor（規格書 §8.6：左右聲道分離的檔案，把指定聲道複製到雙聲道）。
 *
 * 設計取捨（KDoc）：
 * - 只對 ENCODING_PCM_16BIT 立體聲做聲道複製；其他編碼（float、mono 等）一律 passthrough，
 *   **不丟 UnhandledAudioFormatException**——避免單音軌／float 來源讓 configure 失敗。
 * - onConfigure 恆回輸入格式（processor 恆 active），routing 由 [channelProvider] 在每次
 *   queueInput 即時讀取：使用者切換原唱／伴唱時立即生效，不需要重 configure 重開串流。
 *   PASSTHROUGH 時 queueInput 原樣搬移（每幀一次 ByteBuffer copy 的固定成本，家用單機可接受）。
 * - 位元組級數學抽到 [copyStereoChannel]（純函式，JVM 測試覆蓋）。
 * - flip 慣例依 media3 BaseAudioProcessor Javadoc：子類寫完輸出 buffer 後自行 flip。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ChannelCopyAudioProcessor(
    /** 目前要複製的聲道；null = passthrough。音訊執行緒讀取，呼叫端以 AtomicReference 提供。 */
    private val channelProvider: () -> CopyChannel?,
) : BaseAudioProcessor() {

    private var encoding: Int = C.ENCODING_INVALID
    private var channelCount: Int = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount
        // 輸出格式＝輸入格式：聲道複製不改變取樣率、聲道數與樣本數
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val channel = channelProvider()
        val canCopy = channel != null &&
            encoding == C.ENCODING_PCM_16BIT &&
            channelCount == 2 &&
            remaining >= PCM16_STEREO_FRAME_BYTES
        if (!canCopy) {
            // passthrough：原樣搬移到輸出
            replaceOutputBuffer(remaining).put(inputBuffer).flip()
            return
        }
        val input = ByteArray(remaining)
        inputBuffer.get(input)
        replaceOutputBuffer(remaining)
            .put(copyStereoChannel(input, channel!!))
            .flip()
    }
}
