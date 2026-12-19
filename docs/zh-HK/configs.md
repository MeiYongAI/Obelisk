# 戰鬥配置庫

下載一份 `.obelisk.json` 文件，在 **設定 → 戰鬥 → 戰鬥配置 → 導入** 中打開。檢查世界、裝備、技能和消耗品後點 **應用**。預設每輪手動點 **自動**，也可在戰鬥設定中開啟 **人臉觸發自動戰鬥**。

## JPX 默認配置

JPX 2026.11.11 有四個默認方案包含規則。其餘七個流派槽位為空。杖法會根據裝備法傷選擇元素，導入後請先確認當前裝備和可用法術。

| 下載 | 規則數 | 適用範圍 |
| --- | ---: | --- |
| [JPX 單手通用](https://meiyongai.github.io/Obelisk/zh-HK/downloads/jpx-1h.obelisk.json) | 32 | 永久區和異世界 |
| [JPX 單手塔樓](https://meiyongai.github.io/Obelisk/zh-HK/downloads/jpx-1h-tower.obelisk.json) | 32 | 異世界塔樓 |
| [JPX 雙手通用](https://meiyongai.github.io/Obelisk/zh-HK/downloads/jpx-2h.obelisk.json) | 45 | 永久區和異世界 |
| [JPX 杖法通用](https://meiyongai.github.io/Obelisk/zh-HK/downloads/jpx-staff.obelisk.json) | 34 | 永久區和異世界 |

## 雙手武器配置

| 下載 | 規則數 | 適用範圍 |
| --- | ---: | --- |
| [雙手錘 · 通用（JPX）](https://meiyongai.github.io/Obelisk/zh-HK/downloads/jpx-2h-mace.obelisk.json) | 107 | 永久區和異世界，按敵人破甲層數選擇破甲或橫掃 |
| [異世界雙手 · 壓榨界](https://meiyongai.github.io/Obelisk/zh-HK/downloads/isekai-2h-grindfest.obelisk.json) | 43 | 壓榨界，按角色等級補給，按敵人狀態選擇技能 |

## 轉換説明

文件只含可編輯的原生規則，不運行 JPX 腳本。目標選擇與動作可以合併，腳本分支也可以拆成多條規則，因此規則數與源文件行數不同。離線回放覆蓋部分戰鬥情境，實際決策還取決於裝備、狀態和已記錄的回合。先在熟悉的場景試用。

[建立戰鬥配置](battle.md) · [AI Skill](ai-guide.md)
