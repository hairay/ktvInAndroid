package com.hairay.ktv.player

/** 聲道複製的目標（家用 KTV 慣例：左聲道=伴唱、右聲道=原唱）。 */
enum class CopyChannel { LEFT, RIGHT }

/** PCM 16-bit 立體聲的幀大小（左樣本 2 bytes＋右樣本 2 bytes，little-endian）。 */
const val PCM16_STEREO_FRAME_BYTES = 4

/**
 * PCM 16-bit 立體聲的聲道複製（位元組級純函式，JVM 可測試）。
 *
 * 輸入為連續的 4-byte 幀序列（little-endian 16-bit）：每幀 `bytes[i..i+1]` 為左聲道樣本、
 * `bytes[i+2..i+3]` 為右聲道樣本；輸出把指定聲道的樣本複製到兩側（另一側被覆蓋），
 * 幀數、位元組數與非音訊位元都不變。輸入長度非 4 的倍數時，結尾不成幀的位元組原樣保留
 * （理論上不應發生；保守處理不丟資料）。
 */
fun copyStereoChannel(input: ByteArray, channel: CopyChannel): ByteArray {
    val output = ByteArray(input.size)
    var index = 0
    while (index + PCM16_STEREO_FRAME_BYTES <= input.size) {
        val leftHigh = input[index]
        val leftLow = input[index + 1]
        val rightHigh = input[index + 2]
        val rightLow = input[index + 3]
        when (channel) {
            CopyChannel.LEFT -> {
                output[index] = leftHigh
                output[index + 1] = leftLow
                output[index + 2] = leftHigh
                output[index + 3] = leftLow
            }

            CopyChannel.RIGHT -> {
                output[index] = rightHigh
                output[index + 1] = rightLow
                output[index + 2] = rightHigh
                output[index + 3] = rightLow
            }
        }
        index += PCM16_STEREO_FRAME_BYTES
    }
    while (index < input.size) {
        output[index] = input[index]
        index++
    }
    return output
}
