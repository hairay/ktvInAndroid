# 家用 KTV 點歌系統設計規格書

Android 平板單機版｜版本 0.1｜2026-12-15

## 1. 文件目的與範圍

本文件定義一套供家庭使用、運行在 Android 平板上的 KTV 點歌系統。系統以離線運作為主，歌曲來自使用者自己準備的影片檔，另提供選用的線上點歌功能（YouTube 串流，不下載）。內容涵蓋需求、架構、資料庫、核心流程、介面、錯誤處理、測試與里程碑。

不在範圍內：計費、多店管理、多人遠端同步，以及任何下載網路影片的功能。

## 2. 設計原則

1. 離線優先：沒有網路時，所有核心功能都能使用。
2. 單機操作：平板同時是點歌機與遙控器，不需要伺服器。
3. 可復原：當機、沒電、拔除外接儲存後，都能回到可用狀態。
4. 音訊交給硬體：麥克風與迴音效果走外接混音器，App 只輸出伴奏。
5. 合法來源：App 不提供下載網路影片的功能。

## 3. 使用情境與硬體環境

```
Android 平板（App）
  ├─ USB-C／HDMI ──→ 電視（影片＋歌詞）
  ├─ USB 音訊或轉接線 ──→ 混音器 ──→ 擴大機／喇叭
  └─ 外接儲存（SD 卡／USB 隨身碟／SSD，存放歌庫）
麥克風 ──→ 混音器（Echo／Reverb）
```

| 項目 | 需求 |
| --- | --- |
| 平板 | Android 10 以上（建議值，實際依所選函式庫要求為準）；支援 USB-C 影像輸出，最好支援延伸顯示（需實測） |
| 儲存 | 歌庫放外接儲存；MP4 單曲常見上百 MB，容量依歌曲數量規劃 |
| 音訊 | 外接混音器；平板只輸出伴奏，不處理麥克風 |
| 網路 | 非必要，僅線上點歌使用 |

## 4. 功能需求

優先級：P0 為 MVP 必備，P1 為重要，P2 為加分。

| 編號 | 功能 | 優先級 | 說明 |
| --- | --- | --- | --- |
| FR-01 | 選擇歌庫資料夾 | P0 | 用 SAF 選資料夾並保存授權 |
| FR-02 | 歌庫掃描 | P0 | 首次全掃，之後增量掃描，顯示進度 |
| FR-03 | 檔名解析與索引 | P0 | 解析「歌手 - 歌名」，產生拼音與注音首碼 |
| FR-04 | 搜尋 | P0 | 注音首碼、拼音首字母、歌名、歌手、字數、語言 |
| FR-05 | 點歌佇列 | P0 | 加入、插播、置頂、刪除、拖曳排序、清空 |
| FR-06 | 播放控制 | P0 | 播放、暫停、切歌、重唱、音量 |
| FR-07 | 佇列復原 | P0 | 重開 App 後恢復佇列與播放狀態 |
| FR-08 | 雙螢幕 | P1 | 電視播放影片，平板保留點歌介面；不支援時退回備援模式 |
| FR-09 | 原唱／伴唱切換 | P1 | 支援雙音軌與左右聲道兩種檔案 |
| FR-10 | 升降 Key | P1 | 半音調整，不改變播放速度 |
| FR-11 | 最愛與歷史 | P1 | 我的最愛、最近點播、熱門排行 |
| FR-12 | 手動修正拼音 | P1 | 多音字錯誤時，使用者可修正並存回資料庫 |
| FR-13 | 線上點歌 | P2 | YouTube 搜尋與嵌入播放，不下載 |
| FR-14 | 歌詞同步 | P2 | 支援 LRC 歌詞檔；影片已內嵌歌詞則不需要 |

## 5. 非功能需求

以下數值為設計目標，須在實機上驗證。

| 類別 | 目標 |
| --- | --- |
| 效能 | 1 萬首歌庫下，搜尋回應小於 300 ms；已預載的下一首，切歌到出聲小於 1 秒 |
| 可靠性 | 每次佇列變動即寫入資料庫；外接儲存被拔除時不當機 |
| 相容性 | 主要支援 H.264 + AAC 的 MP4；其他格式建議先轉檔 |
| 資源 | 長時間播放與充電時需注意發熱；播放中保持螢幕常亮 |
| 隱私 | 離線資料只存在本機；線上模式遵守 YouTube 條款 |
| 可用性 | 大按鈕、暗色主題（KTV 環境光線暗），單手可操作 |

## 6. 系統架構

```
UI 層（Jetpack Compose）
  搜尋頁｜佇列面板｜播放控制列｜設定頁｜電視畫面（Presentation）
          ↓
ViewModel 層
  SearchViewModel｜QueueViewModel｜PlayerViewModel｜SettingsViewModel
          ↓
Domain／Repository 層
  SongRepository｜QueueRepository｜LibraryScanner｜PinyinIndexer
          ↓
資料與播放層
  Room（SQLite）｜SAF／ContentResolver｜PlayerEngine（ExoPlayer／WebView）
```

| 模組 | 職責 |
| --- | --- |
| LibraryScanner | 掃描資料夾、解析檔名、寫入 song 表 |
| PinyinIndexer | 產生拼音與注音首碼，處理手動修正 |
| SongRepository | 搜尋、最愛、歷史，並整合不同歌曲來源 |
| QueueRepository | 佇列的增刪排序與持久化 |
| PlayerEngine | 播放器抽象介面，本機用 ExoPlayer，線上用 WebView |
| DisplayController | 管理外接螢幕與 Presentation，並處理備援模式 |

技術選型：Kotlin、Jetpack Compose、Media3 ExoPlayer、Room、Coroutines 與 Flow、WorkManager、Storage Access Framework（SAF）。函式庫版本以官方文件為準。

## 7. 資料庫設計

### song

| 欄位 | 型別 | 說明 |
| --- | --- | --- |
| id | Long（PK） | 主鍵 |
| title | String | 歌名 |
| artist | String | 歌手 |
| language | String | 國語、台語、粵語、英語等 |
| titleLength | Int | 歌名字數 |
| zhuyinInitials | String | 注音首碼 |
| pinyinInitials | String | 拼音首字母 |
| source | Enum | LOCAL 或 YOUTUBE |
| uri | String? | 本機檔案 URI（LOCAL 使用，唯一） |
| externalId | String? | 影片 ID（YOUTUBE 使用） |
| audioMode | Enum | STEREO、LEFT\_IS\_BACKING、RIGHT\_IS\_BACKING、DUAL\_TRACK |
| playCount | Int | 播放次數 |
| isFavorite | Boolean | 是否為最愛 |
| addedAt | Long | 加入時間 |
| lastModified | Long | 檔案最後修改時間，用於增量掃描 |

索引：zhuyinInitials、pinyinInitials、artist、title；uri 為唯一索引。

### queue\_item

| 欄位 | 型別 | 說明 |
| --- | --- | --- |
| id | Long（PK） | 主鍵 |
| songId | Long（FK） | 對應 song |
| position | Int | 佇列順序 |
| status | Enum | PENDING、PLAYING、DONE |
| addedAt | Long | 加入時間 |

### play\_history 與 settings

| 表 | 欄位 |
| --- | --- |
| play\_history | id、songId、playedAt |
| settings | key、value（歌庫資料夾 URI、預設音量、Key 偏移、線上模式開關等） |

## 8. 核心流程設計

### 8.1 歌庫掃描

1. 以 ACTION\_OPEN\_DOCUMENT\_TREE 讓使用者選歌庫資料夾，並用 takePersistableUriPermission 保存授權，重開 App 不必重選。
2. 用 ContentResolver 查詢子目錄，不用 DocumentFile 逐一遍歷，以免大歌庫掃描過慢。
3. 第一次全掃；之後比對 lastModified，只處理新增與變動的檔案，已消失的檔案標記為遺失。
4. 在背景執行（Coroutines，必要時用 WorkManager），並顯示進度條。

### 8.2 檔名解析與索引

- 檔名規則：歌手 - 歌名.mp4，解析不到時，整個檔名當作歌名。
- 拼音：可評估 Android 內建 ICU 音譯或 pinyin4j 等函式庫；注音首碼則用拼音對照表轉換。
- 多音字（例如「樂」「行」）一定會出錯，須提供手動修正，修正結果存回資料庫，重新掃描時不覆蓋。
- 第一版僅支援國語注音與拼音；台語、粵語歌曲使用歌名、歌手或分類搜尋。

### 8.3 搜尋

輸入注音或拼音時，以前綴比對 zhuyinInitials 或 pinyinInitials；輸入文字時，比對 title 與 artist。可再依語言、字數篩選。查詢結果以 Flow 回傳，輸入時即時更新。

### 8.4 佇列與播放

- 佇列的每次變動都寫入 queue\_item，重開 App 時依 status 與 position 復原。
- 播放器只載入「目前這首」和「下一首」，佇列變動時同步更新，以達成預載。
- 播放狀態：IDLE、PLAYING、PAUSED、ENDED。歌曲結束自動播放下一首，佇列為空則回到 IDLE。
- 切歌、重唱、暫停由 ViewModel 統一處理，UI 只送出指令。
- 播放期間設定 FLAG\_KEEP\_SCREEN\_ON。

### 8.5 雙螢幕

- 以 DisplayManager 取得外接螢幕（DISPLAY\_CATEGORY\_PRESENTATION），用 Presentation 把播放器畫面顯示到電視。
- 偵測不到可用的外接螢幕，或裝置只支援鏡像時，啟用備援模式：播放器全螢幕，點歌選單以半透明側邊欄叫出。
- 外接螢幕連接或中斷時，自動切換模式，並保留目前播放位置。

### 8.6 音軌、聲道與升降 Key

- 雙音軌檔案：用 ExoPlayer 的 TrackSelectionParameters 切換原唱與伴奏。
- 左右聲道分離的檔案：用自訂 AudioProcessor，把指定聲道複製到雙聲道，依 audioMode 決定使用哪一邊。
- 升降 Key：用 PlaybackParameters 調整音高、速度維持 1.0；半音數 n 對應的音高倍率為 2 的 n/12 次方。建議範圍為 -6 至 +6 半音，音質須實測。

### 8.7 線上點歌（選用，P2）

- 預設關閉，使用者在設定中開啟，且須有網路。
- 以 YouTube Data API 搜尋，結果以 source 為 YOUTUBE 的 song 加入佇列，只保存影片 ID 與標題。
- 以 WebView 載入 YouTube IFrame 官方嵌入播放器播放；官方 Android Player API 已棄用，不使用。
- 線上歌曲不支援原唱／伴唱切換與升降 Key，介面須明確標示。
- 遵守 YouTube API 服務條款與開發者政策，例如顯示服務條款連結、不下載內容，並依政策處理資料保存期限。

## 9. 介面設計

### 平板畫面

| 區域 | 內容 |
| --- | --- |
| 搜尋區 | 搜尋框、注音鍵盤、語言與字數篩選、歌手與分類入口 |
| 結果列表 | 歌名、歌手、最愛按鈕、加入與插播按鈕；本機無結果時顯示「在線上搜尋」（需網路且已啟用） |
| 佇列面板 | 目前播放與待播清單，支援拖曳排序、置頂、刪除 |
| 控制列 | 播放與暫停、切歌、重唱、音量、原唱與伴唱、升降 Key |
| 設定頁 | 歌庫資料夾、重新掃描、拼音修正、線上模式、顯示模式 |

### 電視畫面

顯示影片與歌詞；歌曲接近結束時顯示「下一首」提示；佇列為空時顯示待機畫面與目前最熱門的歌曲。

## 10. 關鍵介面（Kotlin 草案）

以下為簡化草案，Song 等資料類別依第 7 節欄位定義。

```kotlin
enum class SourceType { LOCAL, YOUTUBE }
enum class AudioMode { STEREO, LEFT_IS_BACKING, RIGHT_IS_BACKING, DUAL_TRACK }

sealed interface PlayerEvent {
    object Ready : PlayerEvent
    object Ended : PlayerEvent
    data class Failed(val reason: String) : PlayerEvent
}

interface SongSource {
    val type: SourceType
    suspend fun search(query: String): List<Song>
}

interface PlayerEngine {
    val supportsKeyShift: Boolean
    val supportsAudioMode: Boolean
    val events: Flow<PlayerEvent>
    fun load(current: Song, next: Song?)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setKeyShift(semitones: Int)
    fun setAudioMode(mode: AudioMode)
    fun release()
}
```

ExoPlayer 與 WebView 播放器各自實作 PlayerEngine；UI 依 supportsKeyShift 與 supportsAudioMode 決定是否顯示對應控制項。佇列只依賴介面，不需要知道歌曲來源。

## 11. 錯誤處理

| 情境 | 處理方式 |
| --- | --- |
| 檔案找不到或儲存被拔除 | 跳到下一首，提示使用者，並將歌曲標記為遺失 |
| 影片無法解碼 | 跳過並記錄，提示轉檔為 H.264 + AAC |
| App 當機或平板沒電 | 重開後從 queue\_item 復原佇列 |
| 沒有外接螢幕 | 退回單螢幕備援模式 |
| 線上影片禁止嵌入或載入失敗 | 提示並跳過，移出佇列 |
| 掃描中斷 | 下次啟動時依 lastModified 續掃 |
| 拼音或注音錯誤 | 提供手動修正入口 |

## 12. 法規與授權

- App 不提供下載網路影片的功能。
- 本機歌庫的檔案來源，由使用者自行確保合法。
- 線上點歌僅使用 YouTube 官方嵌入播放器與 API，並遵守其服務條款與開發者政策。
- 本文件不構成法律意見。

## 13. 測試計畫

| 類型 | 項目 |
| --- | --- |
| 單元測試 | 檔名解析、拼音與注音轉換、佇列操作（插播、置頂、重排） |
| 整合測試 | 掃描與增量更新、佇列復原、外接儲存拔除 |
| 實機測試 | 延伸顯示是否可用、HDMI 與 USB 音訊路由、各種影片格式解碼 |
| 壓力測試 | 1 萬首歌庫的掃描與搜尋；連續播放數小時的發熱與穩定性 |

## 14. 開發里程碑

| 階段 | 內容 | 完成標準 |
| --- | --- | --- |
| M1 | 資料夾選擇與掃描入庫 | 可掃描並列出歌曲，重開 App 不需重選資料夾 |
| M2 | 搜尋 | 注音、拼音、歌名、歌手搜尋可用 |
| M3 | 佇列與單螢幕播放 | 可點歌並連續自動播放 |
| M4 | 雙螢幕與備援模式 | 電視播放、平板點歌，不支援時可退回備援 |
| M5 | 音軌、聲道與升降 Key | 原唱與伴唱可切換，Key 可調整 |
| M6 | 最愛、歷史、設定與復原 | 當機後佇列可復原 |
| M7 | 線上點歌（選用） | 可搜尋並以嵌入播放器播放 |

## 15. 風險與待確認事項

| 風險 | 影響 | 對策 |
| --- | --- | --- |
| 平板不支援延伸顯示 | 無法雙螢幕 | 採購前實測；準備備援模式 |
| 老歌庫影片格式不相容 | 無法播放 | 用電腦以 ffmpeg 轉成 H.264 + AAC |
| 歌曲為 MP3+G（CDG） | ExoPlayer 無法直接播放 | 另做 CDG 解析與繪製，或先轉成 MP4 |
| 多音字造成搜尋不準 | 找不到歌 | 提供手動修正，修正結果存回資料庫 |
| HDMI 影像與 USB 音訊同時使用時，音訊路由不如預期 | 聲音從錯誤裝置輸出 | 實機測試，必要時調整音訊輸出方式 |
| WebView 在外接螢幕上顯示異常 | 線上歌曲無法在電視播放 | 實機測試，必要時線上模式改用全螢幕備援 |
| 長時間播放發熱 | 效能下降或當機 | 注意電源與散熱；縮短螢幕亮度 |
