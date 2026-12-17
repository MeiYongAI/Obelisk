<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">HentaiVerse 非官方 Android 客戶端</p>
<p align="center"><a href="README.md">简体中文</a> · <strong>繁體中文（台灣）</strong> · <a href="README.zh-HK.md">繁體中文（香港）</a> · <a href="README.en.md">English</a> · <a href="README.ja.md">日本語</a> · <a href="README.ko.md">한국어</a></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/zh-TW/">首頁</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">下載 Android 版</a> ·
  <a href="https://meiyongai.github.io/Obelisk/zh-TW/screenshots/">功能截圖</a> ·
  <a href="docs/zh-TW/quick-start.md">快速開始</a> ·
  <a href="docs/zh-TW/battle.md">建立戰鬥設定檔</a> ·
  <a href="docs/zh-TW/configs.md">戰鬥設定檔庫</a> ·
  <a href="docs/zh-TW/ai-guide.md">AI Skill</a> ·
  <a href="docs/zh-TW/CHANGELOG.md">更新紀錄</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">回報問題</a>
</p>

Obelisk 用 Kotlin 和 Jetpack Compose 為手機和平板提供原生介面。你可以在永久區和異世界之間切換，管理角色、裝備與物品，在戰鬥中手動選擇動作，或按自己編排的規則執行當前輪次。

<p align="center">
  <img src="docs/images/zh-TW/battle-start.webp" alt="戰前檢查" width="23%">
  <img src="docs/images/zh-TW/battle.webp" alt="戰鬥全景" width="23%">
  <img src="docs/images/zh-TW/report.webp" alt="戰鬥結算" width="23%">
  <img src="docs/images/zh-TW/battle-history.webp" alt="戰鬥統計" width="23%">
</p>

## 開始使用

從 [GitHub Releases](https://github.com/MeiYongAI/Obelisk/releases/latest) 下載最新的 APK，在 Android 8.0（API 26）或更高版本的手機或平板上開啟安裝檔。

1. 登入後在頂部選擇世界。從 **角色**、**集市** 和 **戰鬥** 進入相應頁面。
2. 開啟 **設定 → 戰鬥 → 戰鬥設定檔**，新建設定檔，或匯入[低血喝藥範例](https://meiyongai.github.io/Obelisk/zh-TW/downloads/starter.obelisk.json)。
3. 核對規則順序和可用資源，點 **應用**。預設每輪點 **自動** 啟動。開啟 **設定 → 戰鬥 → 人臉觸發自動戰鬥** 後，從首輪起，前置相機每輪偵測到一張人臉就立即啟動。遇到驗證請自行作答。

## [文件與範例](docs/zh-TW/README.md)

| 你想做什麼 | 從這裡開始 |
| --- | --- |
| 安裝、登入、設定網路和背景控制 | [快速開始](docs/zh-TW/quick-start.md) |
| 在手機上搭建條件和動作，按人格、套裝與場景匹配 | [戰鬥設定檔入門](docs/zh-TW/battle.md) |
| 參考實際設定檔，調整常用法術與目標優先順序 | [永久區杖法範例](docs/zh-TW/staff.md) |
| 讓 AI 生成或修改可匯入的檔案 | [使用 AI Skill](docs/zh-TW/ai-guide.md) · [下載 Skill](https://meiyongai.github.io/Obelisk/zh-TW/downloads/obelisk-battle-config.zip) |
| 查閱 JSON 欄位、運算式和動作名稱 | [檔案格式](docs/zh-TW/format.md) · [動作表](skills/obelisk-battle-config/references/actions.json) |

## 本地開發

在 Windows 上準備 JDK 17 或更高版本和 Android SDK Platform 37，用 Android Studio 開啟倉庫根目錄，或在 PowerShell 執行以下命令。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

除錯版 APK 位於 `app/build/outputs/apk/debug/`。介面原始碼位於 [mobile](app/src/main/java/com/mitahv/mobile/)，頁面解析、網路請求和戰鬥規則位於 [data](app/src/main/java/com/mitahv/mobile/data/)。[本地測試](app/src/test/)包含脫敏頁面樣本和設定檔匯入測試。維護站點請參閱 [Pages 建置與釋出](site/README.zh-TW.md)。

提交問題或改動前，請移除帳號資訊、Cookie、裝置日誌中的個人資料和本機 SDK 路徑。遊戲頁面與可執行操作取決於服務端返回的內容。

## 專案宣告

Obelisk 與 E-Hentai、HentaiVerse 無隸屬關係，未獲得其背書或支援。倉庫尚未附帶許可證，當前未授予再分發或複用本專案的許可。
