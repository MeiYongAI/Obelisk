---
name: obelisk-battle-config
description: 為 Obelisk Android 客戶端建立、修改、解釋或檢查 HentaiVerse 自動戰鬥配置（.obelisk.json），將用户的流派、回復門檻、動作優先級和目標策略轉換成可導入的原生規則。適用於節點畫布及 obelisk-battle-program 格式。
---

# 為 Obelisk 編寫戰鬥配置

讀取 [文件格式與動作表](format.md) 和 [兩條規則的完整範例](../../skills/obelisk-battle-config/assets/starter.obelisk.json)。以用户導出的配置或此範例為起點，保留用户未要求改變的規則、組、開關和順序。只生成數據文件，無需連接遊戲或獲取登入信息。

## 把需求整理成回合決策

1. 確認世界、流派和場景。先從用户給出的文件和描述中提取。缺少影響決策的條件時集中詢問，例如可用道具、法術、閾值是否包含等號，以及資源不足時要繼續攻擊還是交還手動操作。若用户只要一個示例，可沿用範例並説明假設。
2. 按用户的優先級列出每條規則的條件、動作和目標。每回合只執行首個可用的匹配動作。檢查是否有無條件動作遮擋後續規則，或持續為真的條件重複消耗資源。不要擅自增加消耗品、逃跑或手動中斷。
3. 優先用 `conditions` 表達簡單閾值。用 `when` 寫複合判斷，用 `target` 和 `scores` 篩選、排序敵人。逐項核對 `move`、`choice` 的大小寫，未知動作先請用户提供遊戲內名稱或一份導出文件。
4. 推演閾值以下、恰好相等、動作冷卻、目標讀數缺失、沒有可執行動作這幾種情況。若用户需要低血時絕不普攻，治療後緊接同條件的 `Wait`，再放普通攻擊。另行確認生命讀數未知時是否也要交還手動操作。參見[讀數未知和藥水不可用時等待的配置](../../skills/obelisk-battle-config/assets/arena.obelisk.json)。

## 驗證並交付

- 輸出一個 UTF-8 的 `名稱.obelisk.json`。能寫文件時提供文件和簡短的優先級説明。只能回覆文本時給出單個完整 JSON 代碼塊，説明儲存時只取塊內內容。用户要求純 JSON 時只輸出 JSON。
- 有 Python 3.10+ 時從本技能目錄運行 `python scripts/check.py <path>`，項目有虛擬環境時使用該解釋器。修正報錯後重新檢查。此腳本只檢查結構和動作詞表，不能證明表達式能被客戶端解析或角色擁有所需資源。
- 若有 Obelisk 源碼和測試環境，可將 `OBELISK_CONFIG_FILE` 設為候選文件的絕對路徑，運行 `gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest.checkSelectedFile" --rerun-tasks`，完成後恢復環境變量。僅在確實運行過對應檢查時報告通過。
- 給出導入路徑 **設定 → 戰鬥 → 戰鬥配置 → 導入**，提醒核對資源和規則順序。用户自行決定何時應用並啓動本輪。手動驗證、自動匹配綁定及跨輪啓動不能由文件代辦。
