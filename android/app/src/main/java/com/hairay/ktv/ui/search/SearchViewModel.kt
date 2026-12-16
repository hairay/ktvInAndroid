package com.hairay.ktv.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.repo.QueueRepository
import com.hairay.ktv.data.repo.SongRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 搜尋（規格書 §8.3、§9、FR-04）：關鍵字 200ms debounce ＋ 語言／字數／快捷篩選 → 結果 Flow；
 * 歌手入口（§9）：歌手 chip → 歌手清單 → 點選以歌手篩選（與關鍵字互斥）。
 * UI 只送指令顯示狀態，點歌／插播指令轉發 QueueRepository。
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    private val songRepository: SongRepository,
    private val queueRepository: QueueRepository,
) : ViewModel() {

    /** 搜尋關鍵字（歌名／歌手／拼音首碼／注音首碼）。 */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** 語言篩選（null = 全部）。 */
    private val _language = MutableStateFlow<String?>(null)
    val language: StateFlow<String?> = _language.asStateFlow()

    /** 歌名字數篩選（null = 全部）。 */
    private val _titleLength = MutableStateFlow<Int?>(null)
    val titleLength: StateFlow<Int?> = _titleLength.asStateFlow()

    /** 快捷篩選（全部／最愛／最近／熱門，FR-11）。 */
    private val _quickFilter = MutableStateFlow(SongRepository.QuickFilter.ALL)
    val quickFilter: StateFlow<SongRepository.QuickFilter> = _quickFilter.asStateFlow()

    /** 歌手篩選（規格 §9 歌手入口；null = 未選，與關鍵字互斥）。 */
    private val _artistFilter = MutableStateFlow<String?>(null)
    val artistFilter: StateFlow<String?> = _artistFilter.asStateFlow()

    /** 歌手模式（顯示歌手清單供點選）。 */
    private val _artistMode = MutableStateFlow(false)
    val artistMode: StateFlow<Boolean> = _artistMode.asStateFlow()

    /**
     * 結果呈現模式：false＝卡片、true＝緊湊單行列表（列表選擇方式）。
     * 存 ViewModel 而非 rememberSaveable：分頁 when 分支切換會銷毀重組合，
     * rememberSaveable 在此情境不保留（平板實測）， ViewModel 狀態跨分頁存活。
     */
    private val _listMode = MutableStateFlow(false)
    val listMode: StateFlow<Boolean> = _listMode.asStateFlow()

    /** 切換卡片／列表呈現。 */
    fun onListModeChange(enabled: Boolean) {
        _listMode.value = enabled
    }

    /** 一次性 UI 訊息（Snackbar：點歌／插播回饋，AppRoot 統一顯示；列表模式無實體按鈕，尤其需要）。 */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 全部歌手清單（SELECT DISTINCT artist）。 */
    val artists: StateFlow<List<String>> = songRepository.artists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 搜尋結果：query debounce ＋ 各篩選合併後向 SongRepository 查詢。 */
    val results: StateFlow<List<Song>> = combine(
        _query.debounce(SEARCH_DEBOUNCE_MS),
        _language,
        _titleLength,
        _quickFilter,
        _artistFilter,
    ) { query, language, titleLength, quickFilter, artistFilter ->
        SearchParams(query.trim(), language, titleLength, quickFilter, artistFilter)
    }.flatMapLatest { params ->
        songRepository.search(
            params.query,
            params.language,
            params.titleLength,
            params.quickFilter,
            params.artistFilter,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onLanguageChange(language: String?) {
        _language.value = language
    }

    fun onTitleLengthChange(length: Int?) {
        _titleLength.value = length
    }

    fun onQuickFilterChange(filter: SongRepository.QuickFilter) {
        _quickFilter.value = filter
    }

    /** 切換歌手清單顯示（規格 §9 歌手入口）。 */
    fun onArtistModeChange(enabled: Boolean) {
        _artistMode.value = enabled
    }

    /** 選定歌手（null = 清除篩選）；選定後關閉歌手清單。 */
    fun onArtistSelected(artist: String?) {
        _artistFilter.value = artist
        _artistMode.value = false
    }

    /**
     * 點歌／插播（FR-05）。
     * @param insertNext true = 插播（待播第一位）；false = 點歌（待播最後；佇列空則直接播放）
     */
    fun addToQueue(song: Song, insertNext: Boolean) {
        viewModelScope.launch {
            if (insertNext) queueRepository.insertNext(song) else queueRepository.append(song)
            messages.emit(if (insertNext) "已插播：${song.title}" else "已點歌：${song.title}")
        }
    }

    /** 最愛切換（FR-11）。 */
    fun toggleFavorite(song: Song) {
        viewModelScope.launch { songRepository.toggleFavorite(song.id) }
    }

    private data class SearchParams(
        val query: String,
        val language: String?,
        val titleLength: Int?,
        val quickFilter: SongRepository.QuickFilter,
        val artistFilter: String?,
    )

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 200L
    }
}
