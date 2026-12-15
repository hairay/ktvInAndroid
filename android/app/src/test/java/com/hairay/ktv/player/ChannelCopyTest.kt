package com.hairay.ktv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 聲道複製純函式測試（PCM 16-bit little-endian 立體聲，位元組級）。 */
class ChannelCopyTest {

    /** 組一幀（4 bytes，little-endian 16-bit）：左樣本、右樣本。 */
    private fun frame(left: Int, right: Int): ByteArray = byteArrayOf(
        (left and 0xFF).toByte(),
        ((left shr 8) and 0xFF).toByte(),
        (right and 0xFF).toByte(),
        ((right shr 8) and 0xFF).toByte(),
    )

    /** 從幀的第 position 個樣本（0=左、2=右）讀 16-bit little-endian 值。 */
    private fun sampleAt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    @Test
    fun `複製左聲道到雙聲道`() {
        val input = frame(0x1234, 0xABCD)
        val output = copyStereoChannel(input, CopyChannel.LEFT)
        assertEquals(0x1234, sampleAt(output, 0))
        assertEquals(0x1234, sampleAt(output, 2))
    }

    @Test
    fun `複製右聲道到雙聲道`() {
        val input = frame(0x1234, 0xABCD)
        val output = copyStereoChannel(input, CopyChannel.RIGHT)
        assertEquals(0xABCD, sampleAt(output, 0))
        assertEquals(0xABCD, sampleAt(output, 2))
    }

    @Test
    fun `多幀逐幀正確複製`() {
        val input = frame(0x1111, 0x2222) + frame(0x3333, 0x4444) + frame(0x5555, 0x6666)
        val output = copyStereoChannel(input, CopyChannel.RIGHT)
        assertEquals(12, output.size)
        assertEquals(0x2222, sampleAt(output, 0))
        assertEquals(0x4444, sampleAt(output, 4))
        assertEquals(0x6666, sampleAt(output, 8))
    }

    @Test
    fun `負樣本符號位不變`() {
        // 0x8000 為 16-bit 最小值（負數）：複製時符號位必須原樣保留
        val output = copyStereoChannel(frame(0x8000, 0x7FFF), CopyChannel.LEFT)
        assertEquals(0x8000, sampleAt(output, 0))
        assertEquals(0x8000, sampleAt(output, 2))
    }

    @Test
    fun `複製不改變位元組數`() {
        val input = frame(0x0102, 0x0304) + frame(0x0506, 0x0708)
        assertEquals(input.size, copyStereoChannel(input, CopyChannel.LEFT).size)
        assertEquals(input.size, copyStereoChannel(input, CopyChannel.RIGHT).size)
    }

    @Test
    fun `空輸入回空輸出`() {
        assertTrue(copyStereoChannel(ByteArray(0), CopyChannel.LEFT).isEmpty())
    }

    @Test
    fun `不成幀的結尾位元組原樣保留`() {
        // 2 幀＋3 bytes 尾（奇數尾）：結尾 3 bytes 不應被破壞或丟棄
        val tail = byteArrayOf(0x0A, 0x0B, 0x0C)
        val input = frame(0x0102, 0x0304) + frame(0x0506, 0x0708) + tail
        val output = copyStereoChannel(input, CopyChannel.LEFT)
        assertEquals(input.size, output.size)
        assertEquals(0x0102, sampleAt(output, 0))
        assertEquals(0x0102, sampleAt(output, 2))
        for (i in tail.indices) {
            assertEquals(tail[i], output[input.size - tail.size + i])
        }
    }

    @Test
    fun `不足一幀的輸入全數原樣保留`() {
        val input = byteArrayOf(0x01, 0x02, 0x03)
        val output = copyStereoChannel(input, CopyChannel.RIGHT)
        assertTrue(input.contentEquals(output))
    }
}
