package com.hairay.ktv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * song 表的資料存取（規格書 §7）。
 * 搜尋語意依 §8.3：注音／拼音以前綴比對，文字比對 title 與 artist，可依語言與字數篩選。
 */
@Dao
interface SongDao {

    @Insert
    suspend fun insert(song: Song): Long

    @Update
    suspend fun update(song: Song)

    /** 依主鍵衝突時整列更新的寫入；供未來批次匯入等用途。 */
    @Upsert
    suspend fun upsert(song: Song): Long

    @Upsert
    suspend fun upsertAll(songs: List<Song>): List<Long>

    /** 依檔案 URI 取歌（增量掃描的既有比對用；uri 為唯一索引）。 */
    @Query("SELECT * FROM song WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): Song?

    /** 所有本機歌曲（掃描器的增量基準）。 */
    @Query("SELECT * FROM song WHERE source = 'LOCAL'")
    suspend fun getAllLocal(): List<Song>

    @Query("SELECT * FROM song WHERE id = :id")
    suspend fun getById(id: Long): Song?

    @Query("SELECT * FROM song WHERE id = :id")
    fun observeById(id: Long): Flow<Song?>

    /**
     * 搜尋（規格書 §8.3）。
     * @param zhuyinPrefix 注音首碼前綴（空字串表示不以此篩選）
     * @param pinyinPrefix 拼音首字母前綴（空字串表示不以此篩選）
     * @param text 歌名／歌手關鍵字（空字串表示不以此篩選；LIKE 樣式的 % _ 未轉義）
     */
    @Query(
        """
        SELECT * FROM song
        WHERE isMissing = 0
          AND (:zhuyinPrefix = '' OR zhuyinInitials LIKE :zhuyinPrefix || '%')
          AND (:pinyinPrefix = '' OR pinyinInitials LIKE :pinyinPrefix || '%')
          AND (:text = '' OR title LIKE '%' || :text || '%' OR artist LIKE '%' || :text || '%')
          AND (:language IS NULL OR language = :language)
          AND (:titleLength IS NULL OR titleLength = :titleLength)
        ORDER BY playCount DESC, addedAt DESC
        LIMIT :limit
        """,
    )
    fun search(
        zhuyinPrefix: String,
        pinyinPrefix: String,
        text: String,
        language: String?,
        titleLength: Int?,
        limit: Int,
    ): Flow<List<Song>>

    /** 最愛切換（FR-11）。 */
    @Query("UPDATE song SET isFavorite = NOT isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: Long)

    /** 播放次數 +1（開始播放一首時呼叫）。 */
    @Query("UPDATE song SET playCount = playCount + 1 WHERE id = :id")
    suspend fun incrementPlayCount(id: Long)

    /** 熱門排行 TOP N（FR-11）。 */
    @Query("SELECT * FROM song WHERE isMissing = 0 ORDER BY playCount DESC, addedAt DESC LIMIT :limit")
    suspend fun topSongs(limit: Int): List<Song>

    /** 批次更新遺失旗標（掃描後標記消失檔案／清除重新出現者）。ids 以 900 為上限分批。 */
    @Query("UPDATE song SET isMissing = :missing WHERE id IN (:ids)")
    suspend fun setMissingByIds(ids: List<Long>, missing: Boolean)

    /** FR-12 手動修正（拼音）：寫回拼音首碼並標記 pinyinManual；注音欄位與旗標不受影響。 */
    @Query("UPDATE song SET pinyinInitials = :pinyin, pinyinManual = 1 WHERE id = :id")
    suspend fun correctPinyin(id: Long, pinyin: String)

    /** FR-12 手動修正（注音）：寫回注音首碼並標記 zhuyinManual；拼音欄位與旗標不受影響。 */
    @Query("UPDATE song SET zhuyinInitials = :zhuyin, zhuyinManual = 1 WHERE id = :id")
    suspend fun correctZhuyin(id: Long, zhuyin: String)

    /** 最愛清單（FR-11）：Room 觀察查詢（階段 C 由快照改為 Flow，加入最愛立即出現）。 */
    @Query("SELECT * FROM song WHERE isMissing = 0 AND isFavorite = 1 ORDER BY addedAt DESC")
    fun favorites(): Flow<List<Song>>

    /** 熱門排行（FR-11）：Room 觀察查詢，advance 記帳後 playCount 變動即時刷新。 */
    @Query("SELECT * FROM song WHERE isMissing = 0 ORDER BY playCount DESC, addedAt DESC LIMIT :limit")
    fun observeTopSongs(limit: Int): Flow<List<Song>>

    /** 歌手清單（規格 §9 歌手入口）。 */
    @Query("SELECT DISTINCT artist FROM song WHERE isMissing = 0 ORDER BY artist")
    fun observeArtists(): Flow<List<String>>

    /** 依歌手列出歌曲（規格 §9 歌手入口；artist 來自 observeArtists，精確比對）。 */
    @Query("SELECT * FROM song WHERE isMissing = 0 AND artist = :artist ORDER BY title LIMIT :limit")
    fun searchByArtist(artist: String, limit: Int): Flow<List<Song>>

    /**
     * FR-12 同時修正拼音＋注音：以 @Transaction 包住兩個 UPDATE，解決分開呼叫時
     * 雙 UPDATE 非原子的問題（中途狀態可能被其他查詢讀到）。供 [SongDao.correct] 走此路徑。
     */
    @Transaction
    suspend fun correctBoth(songId: Long, pinyin: String, zhuyin: String) {
        correctPinyin(songId, pinyin)
        correctZhuyin(songId, zhuyin)
    }
}
