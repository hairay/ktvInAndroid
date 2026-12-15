package com.hairay.ktv.data.repo

import com.hairay.ktv.data.db.Setting
import com.hairay.ktv.data.db.SettingsDao
import com.hairay.ktv.domain.AudioMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * settings 表的薄封裝（規格書 §7）：歌庫資料夾 URI、預設音量、預設音訊模式等 key-value 設定。
 * UI（SettingsViewModel）與 PlayerViewModel（預設音量）都由此讀寫。
 */
class SettingsRepository(private val settingsDao: SettingsDao) {

    /** settings 表的 key 常數。 */
    object Keys {
        /** SAF tree URI（歌庫資料夾；規格書 §8.1）。可空：尚未選擇。 */
        const val LIBRARY_URI = "libraryUri"

        /** 預設音量（0.0..1.0，字串存放）。 */
        const val DEFAULT_VOLUME = "defaultVolume"

        /** 預設音訊模式（原唱／伴唱；掃描新歌時寫入 song.audioMode，規格書 §8.6）。 */
        const val DEFAULT_AUDIO_MODE = "defaultAudioMode"

        /** 雙音軌檔案的伴唱軌 index（0 起算；預設 1，規格書 §8.6）。 */
        const val DUAL_TRACK_BACKING_INDEX = "dualTrackBackingIndex"
    }

    /** 歌庫資料夾 URI（未設定時 null）。 */
    val libraryUri: Flow<String?> = settingsDao.observe(Keys.LIBRARY_URI)

    /** 預設音量（未設定時 1.0）。 */
    val defaultVolume: Flow<Float> = settingsDao.observe(Keys.DEFAULT_VOLUME)
        .map { it?.toFloatOrNull() ?: DEFAULT_VOLUME_VALUE }

    suspend fun getLibraryUri(): String? = settingsDao.get(Keys.LIBRARY_URI)

    suspend fun setLibraryUri(uri: String) {
        settingsDao.put(Setting(Keys.LIBRARY_URI, uri))
    }

    suspend fun getDefaultVolume(): Float =
        settingsDao.get(Keys.DEFAULT_VOLUME)?.toFloatOrNull() ?: DEFAULT_VOLUME_VALUE

    suspend fun setDefaultVolume(volume: Float) {
        settingsDao.put(Setting(Keys.DEFAULT_VOLUME, volume.coerceIn(0f, 1f).toString()))
    }

    /** 預設音訊模式（未設定時 LEFT_IS_BACKING：沿用舊歌庫「左聲道=伴唱」慣例，規格書 §8.6）。 */
    suspend fun getAudioMode(): AudioMode =
        settingsDao.get(Keys.DEFAULT_AUDIO_MODE)?.let { stored ->
            runCatching { AudioMode.valueOf(stored) }.getOrNull()
        } ?: DEFAULT_AUDIO_MODE_VALUE

    suspend fun setAudioMode(mode: AudioMode) {
        settingsDao.put(Setting(Keys.DEFAULT_AUDIO_MODE, mode.name))
    }

    /**
     * 雙音軌檔案的伴唱軌 index（0 起算；預設 1＝第二軌）。
     * 假設：多數雙音軌伴唱帶的第 2 軌是伴唱（家用 KTV 慣例）；與實際不符時於設定頁改（規格書 §8.6）。
     */
    suspend fun getDualTrackBackingIndex(): Int =
        settingsDao.get(Keys.DUAL_TRACK_BACKING_INDEX)?.toIntOrNull()
            ?: DEFAULT_DUAL_TRACK_BACKING_INDEX

    suspend fun setDualTrackBackingIndex(index: Int) {
        settingsDao.put(Setting(Keys.DUAL_TRACK_BACKING_INDEX, index.toString()))
    }

    private companion object {
        const val DEFAULT_VOLUME_VALUE = 1f

        /** 未設定時的預設聲道模式（沿用舊歌庫「左聲道=伴唱」慣例）。 */
        val DEFAULT_AUDIO_MODE_VALUE = AudioMode.LEFT_IS_BACKING

        /** 雙音軌伴唱軌預設 index（0 起算＝第二軌；假設第二軌是伴唱，規格書 §8.6）。 */
        const val DEFAULT_DUAL_TRACK_BACKING_INDEX = 1
    }
}
