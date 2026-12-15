package com.hairay.ktv.domain

/**
 * 使用者對人聲的偏好（規格書 §10 之外的必要擴充）。
 * 設計理由：檔案結構（[AudioMode]，描述這個檔案的音訊是怎麼錄的）與使用者選擇
 * （[VocalPreference]，描述使用者現在想聽原唱還是伴唱）是兩個不同的概念；
 * 介面的 setAudioMode 維持規格 §10 的簽名不變，新增 setVocalPreference 表達使用者選擇。
 * 家用 KTV 慣例：伴唱為預設（拿麦克风唱歌）。
 */
enum class VocalPreference { BACKING, ORIGINAL }
