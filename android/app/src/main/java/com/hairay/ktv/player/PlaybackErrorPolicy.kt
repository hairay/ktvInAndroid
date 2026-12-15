package com.hairay.ktv.player

/** 播放失敗的處理分流（規格書 §11）。 */
enum class PlaybackFailureKind {
    /** 檔案找不到／儲存被拔除／無權限：標記遺失並移出佇列。 */
    MARK_MISSING,

    /** 無法解碼等非檔案問題：只跳過並提示轉檔，不標記遺失（避免解碼失敗的歌從搜尋消失）。 */
    SKIP_ONLY,
}

/**
 * 依 `PlaybackException.errorCodeName`（如 "ERROR_CODE_IO_FILE_NOT_FOUND"）判定 §11 分流。
 * 頂層純函式，可直接 JVM 單元測試：
 * - `ERROR_CODE_IO_*`（檔案找不到、SAF 權限失效、IO 錯誤）→ [PlaybackFailureKind.MARK_MISSING]；
 * - 其餘（解碼 ERROR_CODE_DECODING_*、格式不支援、AudioTrack、解析容器等）→ [PlaybackFailureKind.SKIP_ONLY]。
 */
fun classifyPlaybackFailure(errorCodeName: String?): PlaybackFailureKind =
    if (errorCodeName != null && errorCodeName.startsWith("ERROR_CODE_IO_")) {
        PlaybackFailureKind.MARK_MISSING
    } else {
        PlaybackFailureKind.SKIP_ONLY
    }
