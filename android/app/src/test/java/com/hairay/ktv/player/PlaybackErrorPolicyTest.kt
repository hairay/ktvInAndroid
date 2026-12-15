package com.hairay.ktv.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** 播放失敗分流測試（規格書 §11：IO 類標遺失、解碼類只跳過不標遺失）。 */
class PlaybackErrorPolicyTest {

    @Test
    fun `檔案找不到標記遺失`() {
        assertEquals(
            PlaybackFailureKind.MARK_MISSING,
            classifyPlaybackFailure("ERROR_CODE_IO_FILE_NOT_FOUND"),
        )
    }

    @Test
    fun `SAF 權限失效標記遺失`() {
        assertEquals(
            PlaybackFailureKind.MARK_MISSING,
            classifyPlaybackFailure("ERROR_CODE_IO_NO_PERMISSION"),
        )
    }

    @Test
    fun `未知的 IO 錯誤也標記遺失`() {
        assertEquals(
            PlaybackFailureKind.MARK_MISSING,
            classifyPlaybackFailure("ERROR_CODE_IO_UNSPECIFIED"),
        )
    }

    @Test
    fun `解碼失敗只跳過`() {
        assertEquals(
            PlaybackFailureKind.SKIP_ONLY,
            classifyPlaybackFailure("ERROR_CODE_DECODING_FAILED"),
        )
    }

    @Test
    fun `格式不支援只跳過`() {
        assertEquals(
            PlaybackFailureKind.SKIP_ONLY,
            classifyPlaybackFailure("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"),
        )
    }

    @Test
    fun `音軌寫入失敗只跳過`() {
        assertEquals(
            PlaybackFailureKind.SKIP_ONLY,
            classifyPlaybackFailure("ERROR_CODE_AUDIO_TRACK_WRITE_FAILED"),
        )
    }

    @Test
    fun `容器解析失敗只跳過`() {
        assertEquals(
            PlaybackFailureKind.SKIP_ONLY,
            classifyPlaybackFailure("ERROR_CODE_PARSING_CONTAINER_MALFORMED"),
        )
    }

    @Test
    fun `null 或未知代碼保守處理為只跳過`() {
        assertEquals(PlaybackFailureKind.SKIP_ONLY, classifyPlaybackFailure(null))
        assertEquals(PlaybackFailureKind.SKIP_ONLY, classifyPlaybackFailure("ERROR_CODE_BEHIND_LIVE_WINDOW"))
    }
}
