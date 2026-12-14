# 用 AI 建立戰鬥設定檔

Obelisk 的 AI Skill 是一組給 AI 助手讀取的說明、範例和檢查工具。你描述角色和戰鬥策略，AI 生成 `.obelisk.json` 檔案，最後由你在 Obelisk 中檢查並匯入。整個過程無需向 AI 提供帳號、密碼、Cookie 或遊戲頁面。

## 取得 Skill

下載 [obelisk-battle-config 繁體中文版](https://meiyongai.github.io/Obelisk/zh-TW/downloads/obelisk-battle-config.zip)，解壓縮後保留完整的資料夾結構。

- **支援 Skill 的助手** 可以將解壓後的 `obelisk-battle-config` 整個目錄放入助手的技能目錄。保留 `SKILL.md`、`references`、`assets`、`scripts` 和 `agents` 的相對位置，重新載入技能後按名稱呼叫。
- **支援檔案上傳的助手** 可以一起上傳 `SKILL.md`、`references/format.md`、`references/actions.json` 和 `assets/starter.obelisk.json`，要求助手遵照這些檔案生成設定檔。如果要修改已有設定檔，再附上自己匯出的 JSON。

## 複製這段需求試試

```text
請用 $obelisk-battle-config 建立一份 Obelisk 戰鬥設定檔。
我在永久區的競技場使用單手流派，已裝備生命藥水。
生命低於 40% 時先試著喝生命藥水，藥水無法使用時等待手動操作。
生命達到 40% 或以上時，攻擊已知生命比例最低的敵人。
無法讀取生命時也請等待手動操作。不要使用其他道具或法術。
請提供完整的 .obelisk.json 檔案，並列出實際通過的檢查。
```

把世界、流派、場景和可用資源換成自己的實際情況。寫清閾值是否包含等號、動作不可用時怎麼辦、優先攻擊誰。若助手只返回程式碼塊，複製其中的 JSON 儲存為 UTF-8 檔案，不要包含程式碼圍欄或額外說明。

## 檢查生成的設定檔

[下載這段需求的參考設定檔](https://meiyongai.github.io/Obelisk/zh-TW/downloads/arena.obelisk.json)，可以對照四條規則的判斷結果。

| 生命與資源 | 預期動作 |
| --- | --- |
| 生命未知 | 等待手動操作 |
| 生命 39%，藥水可用 | 喝生命藥水 |
| 生命 39%，藥水冷卻 | 等待手動操作 |
| 生命 40% 或以上 | 攻擊已知生命比例最低的敵人 |

確認檔案中只有一份設定檔。按優先順序檢查每條規則，特別注意無條件攻擊是否排在治療和等待動作之後。範例要求在生命讀數未知時等待，此時單獨設定「低於 40%」無法滿足要求。

如果電腦上有 Python 3.10 或更高版本，可在解壓後的技能目錄中執行檢查指令碼。下面的 `my.obelisk.json` 替換為實際檔案路徑。

```powershell
python scripts/check.py my.obelisk.json
```

指令碼只檢查檔案結構、標籤、閾值和動作名稱。運算式語法由客戶端在匯入時檢查。匯入成功後還需要核對角色是否擁有相應的道具、法術和技能。詳細欄位見[戰鬥設定檔格式](format.md)。

## 在手機上匯入

1. 進入對應世界，開啟 **設定 → 戰鬥 → 戰鬥設定檔 → 匯入**，選擇生成的 `.obelisk.json` 檔案。
2. 點設定檔名稱，開啟 **規則順序**，檢查低血、藥水冷卻和生命未知時會執行的動作。若需要調整，可在[節點畫布](battle.md)中編輯並儲存。
3. 點 **應用** 或設定 **自動匹配**，回到戰鬥頁點 **自動**。每一輪都由你手動啟動。

若提示檔案無效，先檢查它是否誤存成網頁或包含 Markdown 標記，再讓 AI 對照動作表、版本和運算式逐項修改。不要把整個 Skill 壓縮包匯入 Obelisk。
