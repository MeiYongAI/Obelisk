<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">HentaiVerse 非官方 Android 客戶端</p>
<p align="center"><a href="README.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文（台灣）</a> · <strong>繁體中文（香港）</strong> · <a href="README.en.md">English</a> · <a href="README.ja.md">日本語</a> · <a href="README.ko.md">한국어</a></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/zh-HK/">主頁</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">下載 Android 版</a> ·
  <a href="https://meiyongai.github.io/Obelisk/zh-HK/screenshots/">功能截圖</a> ·
  <a href="docs/zh-HK/quick-start.md">快速開始</a> ·
  <a href="docs/zh-HK/battle.md">建立戰鬥配置</a> ·
  <a href="docs/zh-HK/configs.md">戰鬥配置庫</a> ·
  <a href="docs/zh-HK/ai-guide.md">AI Skill</a> ·
  <a href="docs/zh-HK/CHANGELOG.md">更新日誌</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">報告問題</a>
</p>

Obelisk 用 Kotlin 和 Jetpack Compose 為手機和平板提供原生界面。你可以在永久區和異世界之間切換，管理角色、裝備與物品，在戰鬥中手動選擇動作，或按自己編排的規則執行當前輪次。

<p align="center">
  <img src="docs/images/zh-HK/battle-start.webp" alt="戰前檢查" width="23%">
  <img src="docs/images/zh-HK/battle.webp" alt="戰鬥全景" width="23%">
  <img src="docs/images/zh-HK/report.webp" alt="戰鬥結算" width="23%">
  <img src="docs/images/zh-HK/battle-history.webp" alt="戰鬥統計" width="23%">
</p>

## 開始使用

從 [GitHub Releases](https://github.com/MeiYongAI/Obelisk/releases/latest) 下載最新的 APK，在 Android 8.0（API 26）或更高版本的手機或平板上打開安裝檔。

1. 登入後在頂部選擇世界。通過 **角色**、**集市** 和 **戰鬥** 進入相應頁面。
2. 打開 **設定 → 戰鬥 → 戰鬥配置**，新建配置，或導入[低血喝藥示例](https://meiyongai.github.io/Obelisk/zh-HK/downloads/starter.obelisk.json)。
3. 核對規則順序和可用資源，點 **應用**。預設每輪點 **自動** 啟動。開啟 **設定 → 戰鬥 → 人臉觸發自動戰鬥** 後，從首輪起，前置鏡頭每輪偵測到一張人臉就立即啟動。遇到驗證請自行作答。

## [文件與示例](docs/zh-HK/README.md)

| 你想做什麼 | 從這裏開始 |
| --- | --- |
| 安裝、登入、設定網絡和後台控制 | [快速開始](docs/zh-HK/quick-start.md) |
| 在手機上搭建條件和動作，按人格、套裝與場景匹配 | [戰鬥配置入門](docs/zh-HK/battle.md) |
| 參考實際配置，調整常用法術與目標優先級 | [永久區杖法示例](docs/zh-HK/staff.md) |
| 讓 AI 生成或修改可導入的文件 | [使用 AI Skill](docs/zh-HK/ai-guide.md) · [下載 Skill](https://meiyongai.github.io/Obelisk/zh-HK/downloads/obelisk-battle-config.zip) |
| 查閲 JSON 字段、表達式和動作名稱 | [文件格式](docs/zh-HK/format.md) · [動作表](skills/obelisk-battle-config/references/actions.json) |

## 本地開發

在 Windows 上準備 JDK 17 或更高版本和 Android SDK Platform 37，用 Android Studio 打開倉庫根目錄，或在 PowerShell 運行以下命令。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

調試版 APK 位於 `app/build/outputs/apk/debug/`。界面源碼位於 [mobile](app/src/main/java/com/mitahv/mobile/)，頁面解析、網絡請求和戰鬥規則位於 [data](app/src/main/java/com/mitahv/mobile/data/)。[本地測試](app/src/test/)包含脱敏頁面樣本和配置導入測試。維護站點請參閲 [Pages 構建與發佈](site/README.zh-HK.md)。

提交問題或改動前，請移除帳號信息、Cookie、設備日誌中的隱私數據和本機 SDK 路徑。遊戲頁面與可執行操作取決於服務端返回的內容。

## 項目聲明

Obelisk 與 E-Hentai、HentaiVerse 無隸屬關係，未獲得其背書或支持。倉庫尚未附帶許可證，當前未授予再分發或複用本項目的許可。
