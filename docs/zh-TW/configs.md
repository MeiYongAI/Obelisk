# 戰鬥設定檔庫

下載一份 `.obelisk.json` 檔案，在 **設定 → 戰鬥 → 戰鬥設定檔 → 匯入** 中開啟。檢查世界、裝備、技能和消耗品後點選 **套用**。每輪進入戰鬥後仍需手動點 **自動**。

## JPX 預設設定檔

JPX 2026.11.11 有四個預設方案包含規則。其餘七個流派槽位為空。杖法會根據裝備法傷選擇元素，匯入後請先確認當前裝備和可用法術。

| 下載 | 規則數 | 適用範圍 |
| --- | ---: | --- |
| [JPX 單手通用](https://meiyongai.github.io/Obelisk/zh-TW/downloads/jpx-1h.obelisk.json) | 32 | 永久區和異世界 |
| [JPX 單手塔樓](https://meiyongai.github.io/Obelisk/zh-TW/downloads/jpx-1h-tower.obelisk.json) | 32 | 異世界塔樓 |
| [JPX 雙手通用](https://meiyongai.github.io/Obelisk/zh-TW/downloads/jpx-2h.obelisk.json) | 45 | 永久區和異世界 |
| [JPX 杖法通用](https://meiyongai.github.io/Obelisk/zh-TW/downloads/jpx-staff.obelisk.json) | 34 | 永久區和異世界 |

## 異世界雙手

| 下載 | 規則數 | 適用範圍 |
| --- | ---: | --- |
| [異世界雙手 1.9 · 我來批准](https://meiyongai.github.io/Obelisk/zh-TW/downloads/isekai-2h-1.9-manual.obelisk.json) | 86 | 塔樓和道具界，緊急時可暫停接管 |
| [異世界雙手 1.9 · 幫我批准](https://meiyongai.github.io/Obelisk/zh-TW/downloads/isekai-2h-1.9-auto.obelisk.json) | 86 | 塔樓和道具界，自動嘗試緊急補給 |
| [異世界雙手 · 壓榨界](https://meiyongai.github.io/Obelisk/zh-TW/downloads/isekai-2h-grindfest.obelisk.json) | 43 | 壓榨界，按角色等級補給，按敵人狀態選擇技能 |

### 1.9 選哪一份？

第一次使用建議選 **我來批准**。當生命過低且無法治療時，它會暫停並交還操作。**幫我批准** 會按條件嘗試額外的卷軸和秘藥，無法保障安全時仍會暫停。兩個版本都包含常規補給，都會消耗物品。

兩份設定檔都按等級差選擇五檔策略。共用設定裡的 `autoRecovery` 控制緊急補給，`tier = 0` 自動選檔。塔樓和道具界共用一份檔案。壓榨界請單獨匯入並繫結。

## 轉換說明

檔案只含可編輯的原生規則，不執行 JPX 指令碼。目標選擇與動作可以合併，指令碼分支也可以拆成多條規則，因此規則數與原始檔行數不同。離線回放覆蓋部分戰鬥情境，實際決策還取決於裝備、狀態和已記錄的回合。先在熟悉的場景試用。

[建立戰鬥設定檔](battle.md) · [AI Skill](ai-guide.md)
