package com.hairay.ktv.data.repo

import com.hairay.ktv.data.db.PlayHistoryDao
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.db.SongDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/**
 * 歌曲搜尋與最愛／熱門／最近（規格書 §8.3、FR-04、FR-11）。
 * 搜尋分流（§8.3）：純 ASCII 字母短字串 → pinyinInitials 前綴；注音符號 → zhuyinInitials 前綴；
 * 其餘（含中文）→ title/artist LIKE。可再依語言、字數篩選。
 * 註：SongDao.search 的兩個前綴參數是 AND 語意，因此一次查詢只會啟用其中一種前綴比對
 * （注音與拼音是兩種輸入法，同時混打不在第一版範圍）。
 */
class SongRepository(
    private val songDao: SongDao,
    private val playHistoryDao: PlayHistoryDao,
) {

    /** 快捷篩選（FR-11：全部／最愛／最近／熱門）。 */
    enum class QuickFilter { ALL, FAVORITES, RECENT, HOT }

    /**
     * 資料版本：非 Room 觀察範圍的變動時遞增，重新觸發 flatMapLatest 的下游查詢。
     * （階段 C 起最愛／熱門已改 Room Flow；bumpVersion 機制保留給未來的非觀察型分支，
     * QueueRepository.advance 仍經 ServiceLocator 接線呼叫，成本低、行為一致。）
     */
    private val dataVersion = MutableStateFlow(0)

    /**
     * 搜尋分流（規格書 §8.3、§9）。
     * @param query 關鍵字（呼叫端已 trim）
     * @param language 語言篩選（null 表示不限）
     * @param titleLength 歌名字數篩選（null 表示不限；精確比對）
     * @param quickFilter 快捷篩選：非 ALL 時忽略關鍵字與語言／字數篩選（優先於 [artistFilter]）
     * @param artistFilter 歌手篩選（規格 §9 歌手入口）：與關鍵字互斥，選歌手即列出該歌手全部歌曲
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun search(
        query: String,
        language: String?,
        titleLength: Int?,
        quickFilter: QuickFilter,
        artistFilter: String? = null,
        limit: Int = DEFAULT_SEARCH_LIMIT,
    ): Flow<List<Song>> = dataVersion.flatMapLatest {
        // FR-04/§8.3：前綴比對前剝除查詢中的全部空白（注音輸入可能含空白、拼音首碼欄位無空白，
        // 含空白必匹配失敗）；文字 LIKE 比對使用去頭尾空白後的原文
        val prefixQuery = query.filterNot { it.isWhitespace() }
        val asInitials = isInitialsQuery(prefixQuery)
        val asZhuyin = isZhuyinQuery(prefixQuery)
        val textQuery = query.trim()
        when {
            // 快捷列：最愛／熱門改為 Room 觀察查詢（FR-11，playCount／isFavorite 變動即時刷新）；
            // bumpVersion 機制保留給未來的非觀察型分支
            quickFilter == QuickFilter.FAVORITES -> songDao.favorites()
            quickFilter == QuickFilter.RECENT -> playHistoryDao.observeRecent(RECENT_LIMIT)
                .map { entries -> entries.map { it.song }.distinctBy { it.id } }
            quickFilter == QuickFilter.HOT -> songDao.observeTopSongs(HOT_LIMIT)
            artistFilter != null -> songDao.searchByArtist(artistFilter, limit)

            else -> songDao.search(
                zhuyinPrefix = if (asZhuyin) prefixQuery else "",
                pinyinPrefix = if (asInitials) prefixQuery else "",
                text = if (asInitials || asZhuyin) "" else textQuery,
                language = language,
                titleLength = titleLength,
                limit = limit,
            )
        }
    }

    /** 歌手清單（規格 §9 歌手入口；SELECT DISTINCT artist）。 */
    fun artists(): Flow<List<String>> = songDao.observeArtists()

    /** 熱門排行快照（TvPresentation 待機畫面用；一次拉取）。 */
    suspend fun hotSnapshot(limit: Int): List<Song> = songDao.topSongs(limit)

    /** 最愛切換（FR-11）。 */
    suspend fun toggleFavorite(songId: Long) {
        songDao.toggleFavorite(songId)
        bumpVersion()
    }

    /**
     * 資料版本遞增：供非 Room 觀察的快照清單（最愛／熱門）重新查詢。
     * QueueRepository 在 advance 記帳（playCount+1）後經 ServiceLocator 接線呼叫，熱門榜才會刷新（FR-11）。
     */
    fun bumpVersion() {
        dataVersion.value += 1
    }

    /** 查詢是否為純 ASCII 字母短字串（視為拼音首碼前綴）。 */
    private fun isInitialsQuery(query: String): Boolean =
        query.isNotEmpty() && query.length <= MAX_INITIALS_QUERY_LENGTH &&
            query.all { it.isLetter() && it.code < 0x80 }

    /** 查詢是否只含注音符號（ㄅ–ㄩ，U+3105..U+312F；容許空白）。 */
    private fun isZhuyinQuery(query: String): Boolean =
        query.isNotBlank() && query.all { it.isWhitespace() || it.code in ZHUYIN_CODE_RANGE }

    private companion object {
        /** 超過此長度的 ASCII 查詢視為一般文字（長英文歌名不做首碼比對）。 */
        const val MAX_INITIALS_QUERY_LENGTH = 10

        /** 注音符號 Unicode 範圍 ㄅ–ㄫ＋ㄬ（方言音，U+31A4..）。涵蓋 3105..312F。 */
        val ZHUYIN_CODE_RANGE = 0x3105..0x312F

        const val DEFAULT_SEARCH_LIMIT = 200
        const val RECENT_LIMIT = 50
        const val HOT_LIMIT = 20
    }
}
