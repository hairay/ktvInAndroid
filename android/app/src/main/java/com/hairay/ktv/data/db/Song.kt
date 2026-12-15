package com.hairay.ktv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.domain.SourceType

/**
 * song 表：歌曲 metadata（規格書 §7 欄位定義）。
 * 索引：zhuyinInitials、pinyinInitials、artist、title；uri 為唯一索引（一檔一筆）。
 */
@Entity(
    tableName = "song",
    indices = [
        Index("zhuyinInitials"),
        Index("pinyinInitials"),
        Index("artist"),
        Index("title"),
        Index(value = ["uri"], unique = true),
    ],
)
data class Song(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** 歌名。 */
    val title: String,
    /** 歌手。 */
    val artist: String,
    /** 語言：國語、台語、粵語、英語等（來自頂層資料夾名）。 */
    val language: String,
    /** 歌名字數（不含空白），供字數篩選。 */
    val titleLength: Int,
    /** 注音首碼。 */
    val zhuyinInitials: String,
    /** 拼音首字母。 */
    val pinyinInitials: String,
    val source: SourceType = SourceType.LOCAL,
    /** 本機檔案 URI（SAF document URI，LOCAL 使用，唯一）。 */
    val uri: String? = null,
    /** 影片 ID（YOUTUBE 使用）。 */
    val externalId: String? = null,
    val audioMode: AudioMode = AudioMode.STEREO,
    /** 播放次數。 */
    val playCount: Int = 0,
    /** 是否為最愛。 */
    val isFavorite: Boolean = false,
    /** 加入時間（epoch ms）。 */
    val addedAt: Long,
    /** 檔案最後修改時間（epoch ms），用於增量掃描。 */
    val lastModified: Long,
    /** 規格 §7 之外的必要擴充：檔案消失旗標（§8.1、§11）。 */
    val isMissing: Boolean = false,
    /** 規格 §7 之外的必要擴充：拼音已手動修正，重掃不覆蓋（§8.2/FR-12）。 */
    val pinyinManual: Boolean = false,
    /** 規格 §7 之外的必要擴充：注音已手動修正，重掃不覆蓋（§8.2/FR-12）。 */
    val zhuyinManual: Boolean = false,
)
