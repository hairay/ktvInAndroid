package com.hairay.ktv.data.scanner

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.hairay.ktv.data.db.Song
import com.hairay.ktv.data.db.SongDao
import com.hairay.ktv.data.index.PinyinIndexer
import com.hairay.ktv.domain.AudioMode
import com.hairay.ktv.domain.SourceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 歌庫掃描器（規格書 §8.1、FR-02）。
 * 以 DocumentsContract.buildChildDocumentsUriUsingTree + ContentResolver 遞迴走訪 SAF tree
 * （不用 DocumentFile 逐檔，避免大歌庫掃描過慢），只索引影片檔；解析檔名、產生拼音／注音首碼後
 * 增量寫入 song 表：lastModified 未變者跳過、變動者更新、消失者標 isMissing、重新出現者清旗標；
 * pinyinManual/zhuyinManual 為 true 的首碼欄位不覆蓋（§8.2、FR-12）。
 * 進度以 StateFlow 對外發布；scan() 內部跑在注入的 IO dispatcher，由呼叫端在背景 scope 啟動。
 */
class LibraryScanner(
    context: Context,
    private val songDao: SongDao,
    private val pinyinIndexer: PinyinIndexer,
    /** 新歌的預設聲道結構（settings 的 defaultAudioMode；規格書 §8.6，階段 C 接線）。 */
    private val defaultAudioModeProvider: suspend () -> AudioMode = { AudioMode.LEFT_IS_BACKING },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    /** 掃描狀態。 */
    enum class ScanState { IDLE, RUNNING, DONE, FAILED }

    /**
     * 對外發布的掃描進度。
     *
     * @param estimatedTotal 總數估計：遞迴走訪時把每個資料夾的子項數累計進來，掃描中持續修正。
     */
    data class ScanProgress(
        val state: ScanState = ScanState.IDLE,
        val processedFiles: Int = 0,
        val estimatedTotal: Int = 0,
        val addedCount: Int = 0,
        val updatedCount: Int = 0,
        val markedMissingCount: Int = 0,
        val message: String? = null,
    )

    private val contentResolver: android.content.ContentResolver =
        context.applicationContext.contentResolver

    private val _progress = MutableStateFlow(ScanProgress())

    /** 目前掃描進度（掃描期間持續更新，完成後保留最後狀態）。 */
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    private val scanning = AtomicBoolean(false)

    /**
     * 掃描單一歌庫樹。回傳是否成功完成。
     * 同時僅允許一場掃描（進行中再呼叫回傳 false，不排隊）。
     * 呼叫端負責在背景啟動，例如：
     * `ServiceLocator.applicationScope.launch { scanner.scan(treeUri) }`
     */
    suspend fun scan(treeUri: Uri): Boolean = withContext(ioDispatcher) {
        if (!scanning.compareAndSet(false, true)) return@withContext false
        try {
            _progress.value = ScanProgress(state = ScanState.RUNNING)

            // 必用 getTreeDocumentId：SAF picker 回傳的是 tree URI（.../tree/<docId>，無 document 段），
            // getDocumentId 只接受 document URI，對 tree URI 會拋 IllegalArgumentException
            // （"Invalid URI: ..."，2026-12-16 平板實測「設定目錄後掃描失敗」即此因，已修）。
            val rootDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
            // 增量掃描基準：現有本機歌曲（§8.1：比對 lastModified，只處理新增與變動）
            val existingByUri = songDao.getAllLocal().associateBy { it.uri.orEmpty() }
            val walk = WalkState(treeUri = treeUri, existingByUri = existingByUri)

            val rootReadable = walkChildren(
                parentDocumentId = rootDocumentId,
                language = DEFAULT_LANGUAGE,
                depth = 0,
                walk = walk,
            )
            if (!rootReadable) {
                throw IllegalStateException("無法讀取歌庫資料夾，SAF 授權可能已失效，請重新選擇資料夾")
            }

            // 掃描後未出現的本地歌曲標記遺失；重新出現者清除旗標（§8.1 步驟 3、§11）
            val existingById = existingByUri.values.associateBy { it.id }
            val missingIds = existingByUri.values
                .filter { it.id !in walk.appearedSongIds }
                .map { it.id }
            missingIds.chunked(SQLITE_VARIABLE_CHUNK).forEach { chunk ->
                songDao.setMissingByIds(chunk, missing = true)
            }
            val reappearedIds = walk.appearedSongIds.filter { id ->
                existingById[id]?.isMissing == true
            }
            reappearedIds.chunked(SQLITE_VARIABLE_CHUNK).forEach { chunk ->
                songDao.setMissingByIds(chunk, missing = false)
            }

            val unreadable = walk.unreadableFolders
            _progress.value = _progress.value.copy(
                state = ScanState.DONE,
                markedMissingCount = missingIds.size,
                message = if (unreadable > 0) "完成，但 $unreadable 個資料夾無法讀取" else null,
            )
            true
        } catch (e: CancellationException) {
            // 取消不視為掃描失敗，往上拋還給呼叫端
            throw e
        } catch (e: Exception) {
            // 權限失效／儲存被拔除等：以失敗狀態回報，不讓 App 當機（§11）。
            // logcat 留痕供遠端除錯（UI 只顯示 message，重啟即消失）。
            Log.w(TAG, "歌庫掃描失敗: treeUri=$treeUri", e)
            val reason = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            _progress.value = _progress.value.copy(state = ScanState.FAILED, message = reason)
            false
        } finally {
            scanning.set(false)
        }
    }

    /**
     * 遞迴走訪一個資料夾的子項。回傳此資料夾查詢是否成功。
     * 單一子資料夾讀取失敗只略過該資料夾，不中斷整體掃描。
     */
    private suspend fun walkChildren(
        parentDocumentId: String,
        language: String,
        depth: Int,
        walk: WalkState,
    ): Boolean {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(walk.treeUri, parentDocumentId)
        val cursor = try {
            contentResolver.query(childrenUri, PROJECTION, null, null, null)
        } catch (e: Exception) {
            walk.unreadableFolders += 1
            return false
        }
        if (cursor == null) {
            walk.unreadableFolders += 1
            return false
        }
        cursor.use { c ->
            // 每查一個資料夾就把它子項數累計進估計總數（遞迴總數事先未知）
            _progress.value = _progress.value.copy(estimatedTotal = _progress.value.estimatedTotal + c.count)
            while (c.moveToNext()) {
                val documentId = c.getStringOrNull(IDX_DOCUMENT_ID) ?: continue
                val displayName = c.getStringOrNull(IDX_DISPLAY_NAME) ?: continue
                val mimeType = c.getStringOrNull(IDX_MIME_TYPE).orEmpty()
                val lastModified = if (c.isNull(IDX_LAST_MODIFIED)) 0L else c.getLong(IDX_LAST_MODIFIED)

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    // 頂層資料夾名稱即語言依據；更深的資料夾沿用所屬頂層的語言
                    val childLanguage = if (depth == 0) languageForFolder(displayName) else language
                    walkChildren(documentId, childLanguage, depth + 1, walk)
                } else if (isVideoFile(displayName, mimeType)) {
                    processFile(walk, documentId, displayName, lastModified, language)
                }
            }
        }
        return true
    }

    /** 處理單一影片檔：新增／更新／跳過（lastModified 未變）。 */
    private suspend fun processFile(
        walk: WalkState,
        documentId: String,
        displayName: String,
        lastModified: Long,
        language: String,
    ) {
        val fileUri = DocumentsContract.buildDocumentUriUsingTree(walk.treeUri, documentId).toString()
        val existing = walk.existingByUri[fileUri]
        walk.processedFiles += 1
        _progress.value = _progress.value.copy(processedFiles = walk.processedFiles)

        if (existing != null) {
            walk.appearedSongIds += existing.id
            if (existing.lastModified == lastModified) return // 增量：未變動者跳過

            val parsed = FilenameParser.parse(displayName)
            val fresh = pinyinIndexer.index(parsed.title)
            songDao.update(
                existing.copy(
                    title = parsed.title,
                    artist = parsed.artist,
                    language = language,
                    titleLength = titleLength(parsed.title),
                    // 手動修正過的首碼不覆蓋（§8.2 多音字、FR-12）
                    pinyinInitials = if (existing.pinyinManual) existing.pinyinInitials else fresh.pinyin,
                    zhuyinInitials = if (existing.zhuyinManual) existing.zhuyinInitials else fresh.zhuyin,
                    lastModified = lastModified,
                    isMissing = false,
                ),
            )
            walk.updatedCount += 1
            _progress.value = _progress.value.copy(updatedCount = walk.updatedCount)
        } else {
            val parsed = FilenameParser.parse(displayName)
            val initials = pinyinIndexer.index(parsed.title)
            songDao.insert(
                Song(
                    title = parsed.title,
                    artist = parsed.artist,
                    language = language,
                    titleLength = titleLength(parsed.title),
                    pinyinInitials = initials.pinyin,
                    zhuyinInitials = initials.zhuyin,
                    source = SourceType.LOCAL,
                    uri = fileUri,
                    externalId = null,
                    // 新歌的聲道結構＝settings 的 defaultAudioMode（規格書 §8.6；階段 C 對齊）
                    audioMode = defaultAudioModeProvider(),
                    addedAt = System.currentTimeMillis(),
                    lastModified = lastModified,
                ),
            )
            walk.addedCount += 1
            _progress.value = _progress.value.copy(addedCount = walk.addedCount)
        }
    }

    /** 歌名字數：不含空白。 */
    private fun titleLength(title: String): Int = title.count { !it.isWhitespace() }

    /**
     * 頂層資料夾名稱 → 語言：含「台語／臺語」→台語；含「台」或「臺」→台語（寬鬆 fallback，
     * 相容如「台與男女對唱」的既有資料夾名）；含「國語」→國語；含「粵」或「廣東」→粵語；
     * 純 ASCII 名稱→英語，其餘用設定預設（國語）。
     */
    private fun languageForFolder(folderName: String): String {
        val name = folderName.trim()
        return when {
            name.contains("台語") || name.contains("臺語") -> LANGUAGE_TAIWANESE
            name.contains("台") || name.contains("臺") -> LANGUAGE_TAIWANESE
            name.contains("國語") -> LANGUAGE_MANDARIN
            name.contains("粵") || name.contains("廣東") -> LANGUAGE_CANTONESE
            name.isNotEmpty() && name.all { it.code < 0x80 } -> LANGUAGE_ENGLISH
            else -> DEFAULT_LANGUAGE
        }
    }

    /** 只索引影片檔：MIME 以 video/ 開頭，或副檔名為常見影片格式。 */
    private fun isVideoFile(displayName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("video/")) return true
        val dotIndex = displayName.lastIndexOf('.')
        if (dotIndex < 0 || dotIndex == displayName.length - 1) return false
        return displayName.substring(dotIndex + 1).lowercase() in VIDEO_EXTENSIONS
    }

    /** 單場掃描的行走狀態（由 walkChildren 與 processFile 共用）。 */
    private class WalkState(
        val treeUri: Uri,
        val existingByUri: Map<String, Song>,
        /** 這場掃描中實際出現的既有歌曲 id（用於標記遺失與清除遺失旗標）。 */
        val appearedSongIds: MutableSet<Long> = mutableSetOf(),
        var processedFiles: Int = 0,
        var addedCount: Int = 0,
        var updatedCount: Int = 0,
        var unreadableFolders: Int = 0,
    )

    private companion object {
        const val TAG = "LibraryScanner"
        const val DEFAULT_LANGUAGE = "國語"
        const val LANGUAGE_MANDARIN = "國語"
        const val LANGUAGE_TAIWANESE = "台語"
        const val LANGUAGE_CANTONESE = "粵語"
        const val LANGUAGE_ENGLISH = "英語"

        /** 批次 IN 查詢的分批上限：低於 Android 10 SQLite 的變數綁定上限（999）。 */
        const val SQLITE_VARIABLE_CHUNK = 900

        val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mpg", "mpeg", "avi", "webm", "mov", "m4v")

        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        const val IDX_DOCUMENT_ID = 0
        const val IDX_DISPLAY_NAME = 1
        const val IDX_MIME_TYPE = 2
        const val IDX_LAST_MODIFIED = 3
    }
}

/** 讀取可為 null 的文字欄位。 */
private fun Cursor.getStringOrNull(index: Int): String? = if (isNull(index)) null else getString(index)
