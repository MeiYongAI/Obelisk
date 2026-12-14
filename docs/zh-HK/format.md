# 戰鬥配置檔案格式

一份 `.obelisk.json` 文件只包含一個配置。使用 UTF-8，最大 1 MiB（1,048,576 字節）。在 [入門配置](../../skills/obelisk-battle-config/assets/starter.obelisk.json) 上修改時，保留所有必填字段。文件內的英文標識區分大小寫。

## 文件和標籤

根對象包含 `format`、`version`、`program`。`format` 固定為 `obelisk-battle-program`。全部規則啓用時寫整數 `5`，只要有停用規則就寫 `6`。版本 5 可省略 `enabled`，不能寫 `false`。版本 6 每條都要寫布爾值 `enabled`。建議始終顯式寫出。

`program` 的 `name` 去掉首尾空白後必須非空。三個標籤字段都是非空、無重複的字符串數組。

| 字段 | 允許值 |
| --- | --- |
| `worldTags` | `Persistent` 永久區、`Isekai` 異世界 |
| `buildTags` | `OneHanded` 單手、`TwoHanded` 雙手、`DualWield` 雙持、`Niten` 二天一流、`Staff` 杖法、`Unarmed` 徒手，以及 `OneHandedMage`、`TwoHandedMage`、`DualWieldMage`、`NitenMage` 四種戰法 |
| `sceneTags` | `General` 通用，或從 `Arena` 競技場、`Battle1000` 壓榨界、`Item` 道具界、`Tower` 塔樓、`Colosseum` 浴血擂台、`Encounter` 遭遇戰中選擇 |

`General` 只能單獨出現。標籤用於描述配置，自動匹配由用户在應用中設定。文件不需要本機 `id`、畫布 `layout`、帳戶、人格或套裝綁定。未使用共用設定時 `variables` 寫 `{}`。`blocks` 為按優先級排列的數組，空數組可儲存但不能應用。

## 每條規則的字段

| 字段 | 寫法和含義 |
| --- | --- |
| `enabled` | `true` 參與判斷，`false` 保留但跳過。 |
| `conditions` | 三元組組成的數組，全部滿足才通過。無閾值時寫 `[]`。 |
| `move`、`choice` | 動作類型和名稱，見下表。即使名稱為空也要有 `choice`。 |
| `aim` | `First` 首個敵人、`Last` 末位敵人、`Lowest` 已知生命比例最低者。對自身動作寫 `First`。 |
| `group` | 共用設定的鍵。未分組寫空字符串。 |
| `when` | 以玩家為上下文的表達式字符串，無額外限制時寫 `"true"`。與 `conditions` 同時生效。 |
| `scores` | 目標排序表達式字符串數組。`[]` 使用 `aim`。有評分時按數組順序逐項比較，首個不同項取較大值，平分保留先出現的敵人。 |
| `reason` | `Wait` 顯示的提示文字，其他情況寫空字符串。 |

可選字段有 `target`（對每個敵人求值的篩選表達式）、`scope`（某個流派標識）和 `scene`（具體場景標識）。沒有限制時省略這三個字段。若要限制世界，在 `when` 使用 `world("Persistent")`。`General` 不代表規則中的任意場景。

閾值如 `[["Health", "Below", 40], ["Enemies", "AtLeast", 2]]`，表示生命低於 40% 且可選敵人至少兩個。`Below` 嚴格小於，`AtLeast` 大於等於。`Health`、`Mana`、`Spirit`、`Charge` 使用 0 到 100 的整數百分比，`Enemies` 和 `Round` 使用非負整數。讀數未知時該閾值不通過。

## 動作名稱

| `move` | 可用的 `choice` |
| --- | --- |
| `Attack`、`Defend`、`Focus`、`Spirit`、`Wait` | 空字符串 `""`。依次為攻擊、防禦、專注、切換靈動架勢、等待手動操作。 |
| `Item` | 例如 `Health Potion`、`Mana Draught`、`Spirit Gem`。 |
| `Skill` | 例如 `Shield Bash`、`Great Cleave`、`Scan`、`Flee`。 |
| `Spell` | 例如對自身的 `Cure`、`Regen`，對敵人的 `Imperil`、`Elemental tier 3`。 |

生成前查閲 [完整動作名稱表](../../skills/obelisk-battle-config/references/actions.json)，按 `move` 選擇對應數組中的一個字符串。`Attack`、除 `Flee` 外的技能和對敵法術才需要目標。`Elemental tier 1` 至 `3` 依賴當前裝備的最高法傷元素。動作不可用或找不到目標會繼續向下判斷，`Wait` 則直接交還當前回合。全部規則未命中時不會提交動作。

## 表達式和目標

每個表達式最多 256 個詞法單元，解析遞歸深度最多 40 層。數值 0 為假，非零為真。使用 `and`、`or`、`not`、`==`、`!=`、`<`、`<=`、`>`、`>=`，以及 `+`、`-`、`*`、`/`、`%` 和括號。字符串參數使用雙引號，嵌入 JSON 時要轉義。以下是三個獨立字段的組合示例。

```json
{
  "when": "mp >= 25 and scene(\"Arena\")",
  "target": "known(targetHP) and targetHP > 0",
  "scores": ["boss", "-targetHP"]
}
```

魔力至少 25% 且在競技場時，優先選首領，再選生命比例較低的敵人。任何一項評分未知都會排除該目標。玩家條件用 `hp`，敵人條件用 `targetHP`，兩者不能互換。

- 玩家百分比有 `hp`、`mp`、`sp`、`oc`。絕對值有 `health`、`mana`、`spirit` 及 `maxHealth`、`maxMana`、`maxSpirit`。`stance` 表示靈動架勢是否開啓。
- `alive` 統計可選敵人，`enemies` 統計全部敵人。`round` 是當前輪次，`rounds` 是總輪數，`left` 是後續輪數。`slot`、`targetHP`、`targetMP`、`targetSP`、`boss`、`effect("Imperiled")` 需要敵人上下文。玩家條件可以用 `count(boss) > 0`。
- `ready("Cure")` 查動作是否可用，`cooldown("Cure")` 讀取冷卻。`buff("Regen")` 和 `effect("Imperiled")` 返回剩餘回合，未發現效果返回 -1，永久或自動施法效果返回 9999，無法識別的持續時間為未知。檢測缺少增益可寫 `buff("Regen") < 0`。
- `known(x)` 檢查讀數是否已知，`default(x, y)` 在未知時取 `y`，`between(x, a, b)` 包含兩端，`if(test, yes, no)` 按條件取值。只有條件值已知且非零時規則才通過。需要區別“未知”和零時，先檢查 `known`。

## 共用設定

下例是 `program.variables` 的完整值。`group` 為 `""` 的規則可直接把 `when` 寫成 `"需要治疗"`。

```json
{
  "": {
    "values": [{"scope": "let", "name": "需要治疗", "value": "hp <= 40"}],
    "guards": ["known(hp)"]
  }
}
```

每組都要有 `values` 和 `guards` 兩個數組。組內變量按順序定義，名稱以字母或下劃線開頭，後續可以有數字。支持漢字，不能重名或覆蓋內置字段和邏輯關鍵字。普通引用只能使用已定義的變量。任一 `guards` 表達式不通過，該組所有規則都會跳過，包括組內無條件攻擊。

`let` 在本次決策中求值。`wave` 在本輪保留狀態，`fight` 可跨輪保留到本場戰鬥結束，`slotvar` 按敵人分別保留本輪狀態。`prior("变量名")` 只讀有狀態變量，第一次讀可能為未知。例如用 `default(prior("上次生命"), hp)` 顯式處理缺失的歷史讀數。
