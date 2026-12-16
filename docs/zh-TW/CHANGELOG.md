# 更新紀錄

從 `1.0.0` 起，版本號依序表示主版本、次版本與修訂號。[檢視所有版本](https://github.com/MeiYongAI/Obelisk/releases)

## 1.0.3 · 戰鬥回合銜接與懸浮視窗修正

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.3/Obelisk-1.0.3.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.3)

### 新增與改進

- **回合銜接** 加快戰鬥結果處理，減少更新怪物狀態條時重複計算版面的次數，讓連續出招更順暢。

### 問題修正

- **戰鬥懸浮視窗** 修正懸浮視窗重複出現，以及點選全螢幕返回 Obelisk 後仍有一個視窗留在畫面上、無法拖曳的問題。再次切換到其他應用程式時，只會顯示一個可拖曳的懸浮視窗，並保留上次的位置。

## 1.0.2 · 戰鬥介面與人臉觸發自動戰鬥

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.2/Obelisk-1.0.2.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.2)

### 新增與改進

- **戰鬥介面** 怪物卡片同時顯示生命、魔力和靈力。狀態效果出現或消失時，卡片高度維持不變。人臉偵測進度和取消按鈕移到頂端列。
- **人臉觸發自動戰鬥** 在「設定 → 戰鬥」開啟後，從第一輪起，每輪前置相機偵測到一張人臉就會啟動自動戰鬥。背景偵測需另外開啟。兩項功能預設關閉，畫面不會儲存或上傳。

### 問題修正

- **冷卻顯示** 修正換輪後技能、法術和道具的剩餘冷卻回合數消失的問題。快捷列和操作面板會繼續倒數，換輪本身不會扣除回合數。

## 1.0.1 · 遭遇戰與黎明事件偵測修正

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.1/Obelisk-1.0.1.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.1)

### 新增與改進

- **登入提示** 檢查遭遇戰時，若 E-Hentai 要求重新登入，應用程式會明確提示。

### 問題修正

- **遭遇戰** 修正冷卻時間結束後仍可能偵測不到遭遇戰的問題，並改善對不同格式戰鬥連結的辨識。
- **黎明** 修正首次載入新聞頁面未顯示事件時，可能漏掉黎明的問題。

## 1.0.0 · 裝備升級模擬與戰鬥改進

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.0/Obelisk-1.0.0.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.0)

> **更新提醒** 若使用日期版，請手動下載 APK 直接安裝，無須先移除應用程式。

### 新增與改進

- **裝備** 模擬升級與更換護符，查看屬性變化、材料用量、費用與預估傷害。
- **分享** 裝備名稱分段上色，可複製一般連結或 HVUT 格式的論壇連結。
- **戰鬥** 怪物邊框與編號沿用網頁版的標記顏色，方便辨認目標。
- **小馬驗證** 可旋轉、縮放圖片，調整對比度與銳利化程度。

### 問題修正

- **遭遇戰** 修正無法辨識部分彈出視窗連結，導致漏報的問題。
- **屬性** 修正角色屬性分配表單與裝備屬性讀取不完整的問題。

## 2026.12.16 · 戰鬥修正與效能改善

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.16/Obelisk-2026.12.16.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.16)

- 修正只剩第 10 隻怪物時無法選取目標，導致戰鬥卡住的問題。
- 「技能 → 研習」可同時載入多個分類，縮短等待時間。
- 切換「標準」「鮮豔」「柔和」配色風格時，介面反應更快。

## 2026.12.15 · 首個正式版

[下載 Android 安裝檔](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.15/Obelisk-2026.12.15.apk) · [發行說明與校驗檔案](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.15)

- 支援在應用內下載並驗證新版本，安裝前由 Android 請求確認。
- [下載 JPX 預設設定檔與異世界雙手策略](configs.md)
- **角色和集市** 支援在永久區和異世界間切換，管理屬性、技能和裝備，檢視市場訂單。
- **戰鬥設定檔** 可以在節點畫布上連線條件、邏輯與動作，調整優先順序，單獨停用規則，按人格、裝備套裝和場景匹配設定檔。
- **戰鬥過程** 可透過通知與浮動視窗控制當前輪次。戰鬥結束後可檢視傷害、回合和收支統計。
- **外觀與語言** 支援調整主題顏色、導覽欄和深色模式，並提供簡體中文、繁體中文、英語、日語和韓語介面。
- **文件與工具** 提供[設定檔建立教學](battle.md)、[杖法範例](staff.md)及[生成設定檔的 AI Skill](ai-guide.md)。

## 2026 年 11 月 26 日

- 縮短遊戲頁面間的切換等待時間，重新整理過程中或讀取失敗後仍可繼續導覽。[檢視提交](https://github.com/MeiYongAI/Obelisk/commit/94752b8)

## 2026 年 11 月 24 日

- 調整法術目標選擇，減少自動回合的等待時間。[檢視提交](https://github.com/MeiYongAI/Obelisk/commit/074244d)
- 戰鬥輪次可在當前頁面更新，減少重新載入。[檢視提交](https://github.com/MeiYongAI/Obelisk/commit/d702aed)

## 2026 年 11 月 23 日

- 簡化手機上的技能分類瀏覽、解鎖和升級操作。[檢視提交](https://github.com/MeiYongAI/Obelisk/commit/d728824)
- 可從底部導覽直接開啟頁面選擇器。[檢視提交](https://github.com/MeiYongAI/Obelisk/commit/07f2024)
