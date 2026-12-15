package com.hairay.ktv.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.db.SongDao
import com.hairay.ktv.data.index.correct
import com.hairay.ktv.data.repo.SettingsRepository
import com.hairay.ktv.data.repo.SongRepository
import com.hairay.ktv.data.scanner.LibraryScanner
import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.player.ExoPlayerEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 設定頁（規格書 §9）：歌庫資料夾（選擇＋重掃＋進度）、拼音／注音修正（FR-12）、預設音量。
 * 資料夾選擇由 MainActivity/AppRoot 的 SAF picker 回呼 [onFolderPicked] 進來，
 * 在此 takePersistableUriPermission 保存授權（規格書 §8.1）。
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val songRepository: SongRepository,
    private val scanner: LibraryScanner,
    private val songDao: SongDao,
    private val appContext: Context,
    /** 引擎：雙音軌伴唱軌 index 變更即時套用（規格書 §8.6）。 */
    private val engine: ExoPlayerEngine,
) : ViewModel() {

    /** 一次性 UI 訊息（Snackbar）。 */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** 歌庫資料夾 URI（字串存放；未設定 null）。 */
    val libraryUri: StateFlow<String?> = settingsRepository.libraryUri
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 掃描進度（LibraryScanner 對外發布的 StateFlow 直通）。 */
    val scanProgress: StateFlow<LibraryScanner.ScanProgress> = scanner.progress

    /** 預設音量（0..1）。 */
    val defaultVolume: StateFlow<Float> = settingsRepository.defaultVolume
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    /** 拼音／注音修正的搜尋關鍵字。 */
    private val _correctionQuery = MutableStateFlow("")
    val correctionQuery: StateFlow<String> = _correctionQuery.asStateFlow()

    /** 拼音／注音修正搜尋結果。 */
    val correctionResults: StateFlow<List<Song>> = _correctionQuery
        .debounce(CORRECTION_SEARCH_DEBOUNCE_MS)
        .flatMapLatest { query ->
            songRepository.search(query.trim(), language = null, titleLength = null, quickFilter = SongRepository.QuickFilter.ALL, limit = CORRECTION_RESULT_LIMIT)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 正在修正的歌曲（非 null 時顯示修正 dialog）。 */
    private val _correctingSong = MutableStateFlow<Song?>(null)
    val correctingSong: StateFlow<Song?> = _correctingSong.asStateFlow()

    /** 預設聲道結構（掃描新歌時寫入 song.audioMode；規格書 §8.6，沿用舊歌庫「左=伴唱」慣例）。 */
    private val _defaultAudioMode = MutableStateFlow(AudioMode.LEFT_IS_BACKING)
    val defaultAudioMode: StateFlow<AudioMode> = _defaultAudioMode.asStateFlow()

    /** 雙音軌檔案的伴唱軌 index（0 起算；預設 1＝第二軌，假設可改）。 */
    private val _dualTrackBackingIndex = MutableStateFlow(DEFAULT_DUAL_TRACK_BACKING_INDEX)
    val dualTrackBackingIndex: StateFlow<Int> = _dualTrackBackingIndex.asStateFlow()

    init {
        viewModelScope.launch {
            _defaultAudioMode.value = settingsRepository.getAudioMode()
            val storedIndex = settingsRepository.getDualTrackBackingIndex()
            _dualTrackBackingIndex.value = storedIndex
            engine.setDualTrackBackingIndex(storedIndex)
        }
    }

    /** 設定預設聲道結構（之後掃描的新歌採用；既有歌曲不回溯改）。 */
    fun setDefaultAudioMode(mode: AudioMode) {
        _defaultAudioMode.value = mode
        viewModelScope.launch { settingsRepository.setAudioMode(mode) }
    }

    /** 設定雙音軌檔案的伴唱軌 index（0 起算）：存 settings 並即時套用到引擎。 */
    fun setDualTrackBackingIndex(index: Int) {
        _dualTrackBackingIndex.value = index
        engine.setDualTrackBackingIndex(index)
        viewModelScope.launch { settingsRepository.setDualTrackBackingIndex(index) }
    }

    fun onCorrectionQueryChange(value: String) {
        _correctionQuery.value = value
    }

    /** 選定要修正的歌曲（打開 dialog，兩欄預填現值）。 */
    fun startCorrection(song: Song) {
        _correctingSong.value = song
    }

    fun dismissCorrection() {
        _correctingSong.value = null
    }

    /**
     * 儲存修正（FR-12）：走 SongDao.correct（拼音＋注音一次原子寫入），
     * pinyinManual/zhuyinManual 標記後重掃描不覆蓋。
     */
    fun saveCorrection(pinyin: String, zhuyin: String) {
        val song = _correctingSong.value ?: return
        val newPinyin = pinyin.trim().ifEmpty { null }
        val newZhuyin = zhuyin.trim().ifEmpty { null }
        if (newPinyin == null && newZhuyin == null) return
        viewModelScope.launch {
            songDao.correct(song.id, newPinyin, newZhuyin)
            _correctingSong.value = null
        }
    }

    /**
     * SAF 資料夾選擇結果（規格書 §8.1）：takePersistableUriPermission 保存授權、
     * 寫入 settings，並立即觸發掃描。
     */
    fun onFolderPicked(uri: Uri) {
        viewModelScope.launch {
            try {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (e: SecurityException) {
                messages.emit("無法保存資料夾權限，請重新選擇（${e.message}）")
                return@launch
            }
            settingsRepository.setLibraryUri(uri.toString())
            scan(uri)
        }
    }

    /** 重掃描（增量，§8.1）：libraryUri 未設定時不動作。 */
    fun rescan() {
        val uri = libraryUri.value ?: return
        scan(Uri.parse(uri))
    }

    /** 執行掃描（LibraryScanner 自身管理並發與進度；結果經 scanProgress 對 UI 發布）。 */
    private fun scan(treeUri: Uri) {
        viewModelScope.launch {
            scanner.scan(treeUri)
        }
    }

    fun setDefaultVolume(value: Float) {
        viewModelScope.launch { settingsRepository.setDefaultVolume(value.coerceIn(0f, 1f)) }
    }

    private companion object {
        const val CORRECTION_SEARCH_DEBOUNCE_MS = 200L
        const val CORRECTION_RESULT_LIMIT = 50

        /** 雙音軌伴唱軌預設（0 起算＝第二軌；假設第二軌是伴唱，規格書 §8.6）。 */
        const val DEFAULT_DUAL_TRACK_BACKING_INDEX = 1
    }
}
