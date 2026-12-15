package com.hairay.ktv.domain

import com.hairay.ktv.data.db.Song

/** 歌曲來源（本機檔案 / YouTube）。照規格書 §10 介面草案逐字實作；Song 為 §7 欄位定義。 */
interface SongSource {
    val type: SourceType

    suspend fun search(query: String): List<Song>
}
