# 家用KTV（Android 版）

家用 KTV 點歌系統的 Android 平板單機版，依 `F:\hairay\ktv\家用 KTV 點歌系統設計規格書.md` 開發。
本資料夾為獨立的 Android Studio 專案，與 repo 內的網頁版（`server.js` + `public/`）互不干擾；
repo 總覽見根目錄 `AGENTS.md`。

## 開啟方式

1. 用 Android Studio 開啟 `android/` **資料夾本身**（不是 repo 根目錄）。
2. 首次開啟會自動下載 Gradle 8.7 與各依賴；需可連上 Google Maven 與 Maven Central。

## gradle wrapper

wrapper 已補齊（`gradle/wrapper/gradle-wrapper.jar`＋`gradlew`／`gradlew.bat` 入口腳本，
本機 Gradle 8.7 建置與 63 個測試皆實跑驗證），`./gradlew` 可直接使用。

若拿到**沒有 jar 的新副本**，補救方式擇一：

- **Android Studio（建議）**：直接開啟專案，若提示 wrapper 缺失，
  用選單 `File → Sync Project with Gradle Files` 修復；或開啟終端機執行：
  ```
  gradle wrapper --gradle-version 8.7
  ```
  （需要本機已安裝任一版 Gradle，只跑這一次。）
- 或從任何現有專案複製一份 `gradle-wrapper.jar` 過來。

## 建置與驗證

- JDK 17（Android Studio 內建即可）；SDK compileSdk 34（Studio 會提示安裝）
- 版本釘選見 `gradle/libs.versions.toml`

```bash
./gradlew :app:assembleDebug          # 建置
./gradlew :app:testDebugUnitTest      # 純 JVM 單元測試（63 個 @Test）
```

實機驗證步驟（§15 風險對應，無自動化 UI 測試，請逐項點過）：

1. 首次啟動 → 引導卡選歌庫資料夾（SAF）→ 自動掃描＋進度（FR-01/02；SAF 授權失效的重掃錯誤訊息）。
2. 點歌／插播／置頂／刪除／清空／長按拖曳排序（FR-05；拖曳結束一次 commit）。
3. 播放／暫停／切歌／重唱／音量／升降 Key ±6（FR-06、FR-10；keep-screen-on）。
4. **原唱／伴唱 chips**（FR-09）：左=伴唱／右=伴唱檔實測聲道複製；雙音軌檔實測選軌（伴唱軌可在設定改）。
5. **雙螢幕**（FR-08）：HDMI／Cast 外接螢幕 → 電視出現播放畫面＋歌名，剩 <30 秒出現「下一首」，佇列空時待機＋熱門前 5；拔線 → 自動退回備援模式（全螢幕影片＋半透明側欄）；備援模式播放中閒置 10 秒自動隱藏側欄／控制列（任何觸控恢復、暫停時必顯示）。
6. 搜尋：注音鍵盤、拼音／注音首碼、歌手入口、語言／字數／快捷列（FR-04、FR-11、§9）；
   結果可切換卡片／緊湊列表（列表模式：點擊列＝點歌、長按＝插播、⭐ 切換最愛）。
7. 設定：預設聲道結構、雙音軌伴唱軌、拼音／注音修正（重掃不覆蓋，FR-12）、預設音量。
8. 播放中殺 App → 重開佇列復原（FR-07）＋開機續掃（§11）。

## 依賴版本表

| 依賴 | 版本 | 用途 |
| --- | --- | --- |
| AGP / Kotlin | 8.5.2 / 2.0.20 | 建置／語言 |
| Compose BOM | 2024.09.02 | Compose UI／material3（含 material-icons-extended） |
| lifecycle | 2.8.6 | `viewModel { … }`、collectAsStateWithLifecycle |
| Room | 2.6.1（KSP） | 資料庫 |
| kotlinx-coroutines | 1.8.1 | Flow／協程 |
| androidx.media3（exoplayer＋ui） | 1.4.1 | ExoPlayer 引擎、Presentation/備援 PlayerView |
| sh.calvin.reorderable:reorderable | 2.4.3 | 佇列拖曳排序（查證記錄見 libs.versions.toml） |

API 查證記錄（media3 1.4.1 原始碼逐行核對）：`BaseAudioProcessor.onConfigure(AudioFormat)`／
`replaceOutputBuffer` 需自行 `flip()`；`DefaultRenderersFactory.buildAudioSink(Context, Boolean, Boolean)`
三參數（無 offload）；`DefaultAudioSink.Builder(Context).setAudioProcessors(AudioProcessor[])`；
`Player.replaceMediaItems/addMediaItem/removeMediaItem/setAudioAttributes(handleAudioFocus)`；
`TrackSelectionOverride(TrackGroup, index)`＋`setOverrideForType/clearOverridesOfType`。
material3 1.3.0（BOM 2024.09.02）的 dropdown anchor 為 `MenuAnchorType`（1.4.0 才改名 `ExposedDropdownMenuAnchorType`）。

## 里程碑

| 里程碑 | 狀態 |
| --- | --- |
| M1 專案鷹架＋資料層（Room 四表、掃描、檔名解析、拼音注音） | ✅ 階段 A |
| M2 歌庫掃描進度／遺失標記／增量 | ✅ 階段 A |
| M3 搜尋＋點歌佇列（注音鍵盤、歌手入口、最愛／最近／熱門、拖曳排序） | ✅ 階段 B＋C |
| M4 雙螢幕與備援模式（Presentation、DisplayController、待機熱門榜） | ✅ 階段 C |
| M5 音軌／聲道／升降 Key（聲道複製 AudioProcessor、雙音軌選軌、原唱伴唱 chips、audio focus） | ✅ 階段 C |
| M6 播放引擎與佇列復原（ExoPlayerEngine、QueueRepository、restore） | ✅ 階段 B |
| M7 線上點歌（P2）＋歌詞（FR-14） | ❌ 未實作（保留介面：SongSource/SourceType、外語歌以文字搜尋） |

## 已知限制

- **鏡像偵測**：僅以「有無 presentation display」判斷（§8.5）；裝置只支援鏡像時仍會嘗試 Presentation，
  失敗由 try-catch 退回備援模式，不會崩潰。
- **DUAL_TRACK 單音軌退化**：檔案只有一條音軌時選軌無效，自動退化為 stereo 直通；
  「哪軌是伴唱」假設第二軌（settings `dualTrackBackingIndex` 預設 1，設定頁可改）。
- **掃描一律預設 LEFT_IS_BACKING**（沿用 KTV 歌庫「左聲道=伴唱」慣例）：真正的立體聲檔
  （普通 MV）會被當聲道分離檔做聲道複製，伴唱／原唱兩個 chip 都不是原聲；目前**沒有單首歌
  audioMode 修正 UI**（只能改設定預設、影響之後掃描的新歌）——列為後續改進項。
- **聲道複製只處理 16-bit 立體聲**：float／mono 來源 passthrough（不做聲道複製）。
- **多音字**（「樂」「行」）拼音注音必錯 → 靠設定頁手動修正（FR-12，重掃不覆蓋）。
- 語言分類由頂層資料夾名判斷（國語／台語／粵語／英語），非清單內的資料夾歸國語。
- 備援模式側欄半透明（black 60%）；雙螢幕模式平板不顯示影片（在電視）。
- 無自動化 UI／播放測試：請依上節實機驗證步驟逐項檢查。

## 舊歌庫 .mpg → mp4 轉檔

App 播放端以 H.264 + AAC 的 MP4 為主要相容目標（規格書 §5）。舊歌庫的 `.mpg` 需先轉檔：

```bash
ffmpeg -i in.mpg -c:v libx264 -crf 20 -c:a aac -b:a 192k out.mp4
```

批次轉檔（PowerShell）：

```powershell
Get-ChildItem -Recurse -Filter *.mpg | ForEach-Object {
  ffmpeg -i $_.FullName -c:v libx264 -crf 20 -c:a aac -b:a 192k ($_.FullName -replace '\.mpg$', '.mp4')
}
```

## 注意事項

- 歌庫來源為 SAF tree URI，App 不申請任何儲存權限。
- Room entity 的枚舉欄位以名稱字串存入資料庫；`queue_item.status` 查詢中使用 `'DONE'` 等字面值。
- 專案維持 UTF-8（歌庫資料夾名稱為繁體中文）。
- Presentation（電視畫面）用傳統 View 而非 Compose：Compose 在 Presentation 視窗需手動掛
  ViewTreeLifecycleOwner，風險高；單一資訊畫面 TextView 足夠（取捨見 `TvPresentation` KDoc）。
