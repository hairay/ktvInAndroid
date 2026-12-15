# AGENTS.md

## Overview

零依賴的 KTV 網頁點歌系統：單檔後端 `server.js`（Node 內建 http、CommonJS）＋原生 JS 前端 `public/`。**沒有 package.json、沒有任何 npm 依賴、無建置/打包**。

## Run

```
node server.js        # 預設 port 3000；PORT 環境變數可改；綁 0.0.0.0 供區網手機當遙控器
```

外部依賴：`ffmpeg` 必須在 PATH 上（`server.js` 用 `spawn('ffmpeg', ...)` 把 `.mpg` 轉 `.mp4`：libx264 ultrafast、CRF 20、AAC 192k、`+faststart`）。ffmpeg 缺席時 `/api/video/:songId` 失敗，除非該歌已入快取。批次預轉檔端點 `/api/transcode-all`（並發 2）。

## Architecture

- 前端改完重新整理即生效，無需任何建置步驟。
- 狀態全在記憶體（`current`、`queue`、`audioMode`、`lastCommand`），**重啟即清空待播佇列**，無持久化。
- 即時同步靠 SSE：`GET /api/events`。**鐵則：任何會改狀態的端點都必須呼叫 `broadcastState()`**，漏掉其他裝置就不會同步。
- 跨裝置指令（重唱/暫停）以單調遞增 `lastCommand.seq` 廣播，客戶端比較 seq 去重後才執行。
- `/api/video/:songId` 會等待隨選轉檔完成才回應，並支援 HTTP Range。
- 聲道切換在前端用 Web Audio API（ChannelSplitter → 4 GainNode → Merger）完成，**不在 ffmpeg 做**。KTV 慣例：左聲道=伴唱、右聲道=原唱。AudioContext 需使用者手勢才初始化（綁在點歌等使用者手勢事件上）。
- 前端 `remoteMode` 只是 CSS class 版面切換（手機=遙控器、電視=播放器）；實際操作播放器的程式碼由 `!remoteMode` 閘門控制。

## Song Library & Naming

- 歌曲庫就是 repo 根目錄本身：啟動時 `scanSongs(__dirname)` 遞迴掃描所有 `.mpg`（副檔名比對不分大小寫；排除 `cache/`、`public/`、`node_modules/`、點開頭項目）。**頂層資料夾名稱即分類（category）**；直接放在根目錄的 `.mpg` 其 category 為 `未分類`。掃描只跑一次——新增歌曲後必須重啟才會出現。
- 歌曲 ID = `SHA1(相對路徑)` 前 10 碼十六進位（見 `parseSongMetadata`）。**重新命名或搬移歌曲檔/資料夾會改變 ID**，並使 `cache/` 內對應 `.mp4` 變孤兒——不會自動清除也不報錯，只會默默重轉佔空間。
- 檔名即 metadata（`parseSongMetadata` 三種模式，加歌必須遵守，否則歌名/歌手解析錯）：
  - `NN 歌名  歌手`（rank 後 1+ 空白；歌名與歌手之間需 2 個以上空白）→ TOP20 排行榜格式，解析出 rank
  - `歌手-歌名` / `歌手_歌名` / `歌手~歌名`；**任何含 `-`/`_`/`~` 的檔名都會在第一個分隔符處拆成 歌手/歌名，左側不會被驗證是否為歌手**；結尾 `_揚聲` 會剝除；歌手內連續空白合併成 `、`
  - 其餘整串視為純歌名，歌手預設 `群星 / KTV伴唱`

## Cache

`cache/` 存執行期產生的 MP4 轉檔快取。可隨時整個安全刪除（會依需求重轉）；不應提交、不應手動編輯。

## Conventions / Gotchas

- Windows 主機，資料夾名稱為繁體中文（如 `台與男女對唱`）——**保持 UTF-8 編碼**；掃描用 `path.sep` 分割相對路徑。
- 已是 git repo（main 分支）。網頁版無測試、無 lint；Android 版有 63 個純 JVM 單元測試（指令見 android/README.md）；兩者皆無 CI、無 typecheck。
- 本 repo 現有**兩套系統**：上述網頁版（根目錄）＋ `android/`（Android 單機版，見下節）；互不干擾，勿交叉引用。

## android/（Android 平板單機版）

獨立 Android Studio 專案（Compose＋Room＋Media3 ExoPlayer，規格書同一份）。**二進位產物（build/ 輸出、圖示 PNG 等）不納入版本管理**；`gradle-wrapper.jar` 為已記載的例外，已於本機建置補齊存在於專案內（`./gradlew` 可直接使用，詳見 `android/README.md`）。

- 架構：UI（Compose, `ui/`）→ ViewModel（`ui/*/`）→ Repository（`data/repo/`，QueueRepository 是佇列單一真相、操作以 Mutex 序列化）→ Room（`data/db/`）＋ ExoPlayerEngine（`player/`，實例在 `ServiceLocator`＝Application scope，雙螢幕 Presentation/備援 PlayerView 掛同一個 player）＋雙螢幕（`display/`）。
- 版本釘選集中在 `android/gradle/libs.versions.toml`（AGP 8.5.2、Kotlin 2.0.20、Compose BOM 2024.09.02、Room 2.6.1、media3 1.4.1、reorderable 2.4.3——選版都要查證）。
- 測試：純 JVM 邏輯（檔名解析、拼音注音、佇列復原/重排、Key、音訊路由、聲道複製、錯誤分流）在 `app/src/test`，`./gradlew :app:testDebugUnitTest`；本機無 Android SDK 時可用「kotlinc 編譯純 JVM 子集＋room-common/coroutines/junit jar＋JUnitCore」的 harness 驗證。
- **資料層檔案唯例外可改的紀律**：`data/db/`、`data/scanner/`、`data/index/`、`data/queue/`、`domain/` 為已審查檔案，改動須有明確例外授權（如 SongDao 補查詢）；越改越要 KDoc 說明原因。
- ffmpeg 關係：網頁版**即時**隨選轉檔（.mpg→.mp4，ffmpeg 在 PATH）；Android 版不做轉檔，要求歌庫**預先**轉為 H.264+AAC MP4，無法播放的歌會跳過（IO 錯誤標遺失、解碼錯誤僅移出）。
- 歌庫資料夾以 SAF tree URI 保存（`ACTION_OPEN_DOCUMENT_TREE`＋`takePersistableUriPermission`）；頂層資料夾名＝語言分類；檔名解析規則與網頁版相近但**依類型優先（`-` 恆優先）**，差異見 `FilenameParser` KDoc。

## Verification

改動後驗證方式（無自動化測試可跑）：

```
node server.js
curl http://localhost:3000/api/songs    # 或開瀏覽器實際點一遍
```

改狀態相關程式碼時，額外確認 SSE（`/api/events`）有收到 `broadcastState()` 的推送。
