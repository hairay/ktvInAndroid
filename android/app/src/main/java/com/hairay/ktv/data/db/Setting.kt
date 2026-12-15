package com.hairay.ktv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** settings 表：key-value 設定（歌庫資料夾 URI、預設音量、Key 偏移、線上模式開關等，規格書 §7）。 */
@Entity(tableName = "settings")
data class Setting(
    @PrimaryKey
    @ColumnInfo(name = "key")
    val key: String,
    val value: String,
)
