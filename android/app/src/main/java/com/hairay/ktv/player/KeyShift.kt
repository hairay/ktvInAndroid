package com.hairay.ktv.player

import kotlin.math.pow

/** 升降 Key 建議下限（規格書 §8.6）。 */
const val MIN_KEY_SHIFT = -6

/** 升降 Key 建議上限（規格書 §8.6）。 */
const val MAX_KEY_SHIFT = 6

/**
 * 半音數 → 音高倍率（規格書 §8.6：2^(n/12)，速度維持 1.0）。
 * 頂層純函式，可直接 JVM 單元測試；夾限由 [clampKeyShift] 或呼叫端負責。
 */
fun semitonesToPitch(semitones: Int): Float = 2.0.pow(semitones / 12.0).toFloat()

/** 半音數夾限到建議範圍 [MIN_KEY_SHIFT]..[MAX_KEY_SHIFT]。頂層純函式，可直接 JVM 單元測試。 */
fun clampKeyShift(semitones: Int): Int = semitones.coerceIn(MIN_KEY_SHIFT, MAX_KEY_SHIFT)
