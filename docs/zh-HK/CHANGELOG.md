# 更新日誌

由 `1.0.0` 起，版本號依次表示主版本、次版本及修訂號。[查看所有版本](https://github.com/MeiYongAI/Obelisk/releases)

## 1.0.4 · 戰前檢查、戰鬥統計與雙世界備份

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.4/Obelisk-1.0.4.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.4)

### 新增與改進

- **戰前檢查** 在挑戰的「開始」視窗查看藥品存量和裝備狀態，可直接買藥、修理裝備，確認後再開戰。

- **戰鬥統計** 獨立頁面可按日期和戰鬥模式篩選，查看精力消耗、分類掉落和單場詳情，並可刪除單場記錄或篩選結果。

- **戰鬥日誌** 可在設定開啟儲存功能，將即時或已儲存的日誌匯出為 TXT。道具顯示圖示，裝備名稱按品質上色。

- **備份與還原** 在同一頁管理兩個世界的戰鬥記錄、設定檔與綁定、怪物禮物和顯示偏好。支援本機 JSON 和 WebDAV，還原前可預覽內容。

- **網站測速** 點按「測速」即可查看以毫秒和顏色標示的延遲。

### 問題修正

- **遭遇戰** 修正遭遇戰未計入統計、結束後未顯示結算頁的問題。「返回」會回到開戰前的頁面。提醒通知改用鈴鐺圖示。

- **顯示與翻譯** 修正手勢導覽列截斷統計頁底部，以及開啟附有日誌的詳情時畫面跳動的問題。補齊水晶、靈魂碎片、裝備損壞和部分招架等中文翻譯，統一裝備名稱和配色。小馬示例改用向量圖，減少深色模式的鋸齒。

## 1.0.3 · 戰鬥回合銜接與懸浮視窗修正

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.3/Obelisk-1.0.3.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.3)

### 新增與改進

- **回合銜接** 加快處理戰鬥結果，減少更新怪物狀態條時重複計算版面的次數，讓連續出招更流暢。

### 問題修正

- **戰鬥懸浮視窗** 修正懸浮視窗重複顯示的問題。點按全螢幕返回 Obelisk 時，懸浮視窗會消失。再次切換至其他應用程式時，才會在上次的位置顯示一個可拖動的懸浮視窗。

## 1.0.2 · 戰鬥介面與人臉觸發自動戰鬥

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.2/Obelisk-1.0.2.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.2)

### 新增與改進

- **戰鬥介面** 怪物卡片同時顯示生命、魔力和靈力。狀態效果出現或消失時，卡片高度保持不變。人臉偵測進度及取消按鈕移至頂欄。
- **人臉觸發自動戰鬥** 在「設定 → 戰鬥」開啟後，由首輪起，每輪前置鏡頭偵測到一張人臉就會啟動自動戰鬥。背景偵測需另行開啟。兩項功能預設關閉，畫面不會儲存或上載。

### 問題修正

- **冷卻顯示** 修正換輪後技能、法術及道具的剩餘冷卻回合數消失的問題。快捷列及操作面板會繼續倒數，換輪本身不會扣減回合數。

## 1.0.1 · 遭遇戰與黎明事件偵測修正

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.1/Obelisk-1.0.1.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.1)

### 新增與改進

- **登入提示** 檢查遭遇戰時，如 E-Hentai 要求重新登入，應用程式會顯示提示。

### 問題修正

- **遭遇戰** 修正冷卻時間結束後仍可能偵測不到遭遇戰的問題，並改善對不同格式戰鬥連結的識別。
- **黎明** 修正首次載入新聞頁面未顯示事件時，可能漏報黎明的問題。

## 1.0.0 · 裝備升級模擬與戰鬥改進

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.0/Obelisk-1.0.0.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.0)

> **更新提示** 如正使用日期版，請手動下載 APK 直接安裝，毋須先移除應用程式。

### 新增與改進

- **裝備** 模擬升級和更換護符，查看屬性變化、材料用量、費用和預計傷害。
- **分享** 裝備名稱分段顯色，可複製一般連結或 HVUT 格式的討論區連結。
- **戰鬥** 怪物邊框和編號沿用網頁版的標記顏色，方便辨認目標。
- **小馬驗證** 可旋轉、縮放圖片，調校對比度和銳化程度。

### 問題修正

- **遭遇戰** 修正未能辨認部分彈出式視窗連結，導致漏報的問題。
- **屬性** 修正角色屬性分配表格和裝備屬性讀取不完整的問題。

## 2026.12.16 · 戰鬥修正與效能改善

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.16/Obelisk-2026.12.16.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.16)

- 修正只剩第 10 隻怪物時無法選取目標，導致戰鬥卡住的問題。
- 「技能 → 研習」可同時載入多個分類，縮短等候時間。
- 切換「標準」「鮮豔」「柔和」配色風格時，介面反應更快。

## 2026.12.15 · 首個正式版

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.15/Obelisk-2026.12.15.apk) · [發行説明與校驗文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.15)

- 支持在應用內下載並校驗新版本，安裝前由 Android 請求確認。
- [下載 JPX 默認配置與異世界雙手策略](configs.md)
- **角色和集市** 支持在永久區和異世界間切換，管理屬性、技能和裝備，查看市場訂單。
- **戰鬥配置** 可以在節點畫布上連接條件、邏輯與動作，調整優先級，單獨停用規則，按人格、裝備套裝和場景匹配配置。
- **戰鬥過程** 可通過通知與浮動視窗控制當前輪次。戰鬥結束後可查看傷害、回合和收支統計。
- **外觀與語言** 支持調整主題顏色、導航欄和深色模式，並提供簡體中文、繁體中文、英語、日語和韓語界面。
- **文件與工具** 提供[配置建立教程](battle.md)、[杖法示例](staff.md)及[生成配置的 AI Skill](ai-guide.md)。

## 2026 年 11 月 26 日

- 縮短遊戲頁面間的切換等待時間，刷新過程中或讀取失敗後仍可繼續導航。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/94752b8)

## 2026 年 11 月 24 日

- 調整法術目標選擇，減少自動回合的等待時間。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/074244d)
- 戰鬥輪次可在當前頁面更新，減少重新加載。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/d702aed)

## 2026 年 11 月 23 日

- 簡化手機上的技能分類瀏覽、解鎖和升級操作。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/d728824)
- 可從底部導航直接打開頁面選擇器。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/07f2024)
