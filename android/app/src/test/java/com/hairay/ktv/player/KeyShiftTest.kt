package com.hairay.ktv.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** 升降 Key 純函式測試（規格書 §8.6：音高倍率 2^(n/12)，速度維持 1.0；夾限 -6..+6）。 */
class KeyShiftTest {

    @Test
    fun `零半音為原音高`() {
        assertEquals(1f, semitonesToPitch(0), 1e-6f)
    }

    @Test
    fun `上升12半音為兩倍`() {
        assertEquals(2f, semitonesToPitch(12), 1e-6f)
    }

    @Test
    fun `下降12半音為一半`() {
        assertEquals(0.5f, semitonesToPitch(-12), 1e-6f)
    }

    @Test
    fun `夾限在負6到正6`() {
        assertEquals(-6, clampKeyShift(-12))
        assertEquals(-6, clampKeyShift(Int.MIN_VALUE))
        assertEquals(6, clampKeyShift(99))
        assertEquals(6, clampKeyShift(Int.MAX_VALUE))
        assertEquals(3, clampKeyShift(3))
        assertEquals(0, clampKeyShift(0))
    }
}
