package com.hairay.ktv.domain

/**
 * 音訊模式（原唱／伴唱）。照規格書 §10 介面草案逐字實作。
 * 規格書 §8.6：DUAL_TRACK 用軌道切換，LEFT/RIGHT_IS_BACKING 用聲道分離；
 * 伴唱命名沿用家用 KTV 慣例（左聲道=伴唱、右聲道=原唱）。
 */
enum class AudioMode { STEREO, LEFT_IS_BACKING, RIGHT_IS_BACKING, DUAL_TRACK }
