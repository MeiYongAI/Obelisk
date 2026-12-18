# 建置和釋出 Obelisk Pages

[简体中文](README.md) · [繁體中文（台灣）](README.zh-TW.md) · [繁體中文（香港）](README.zh-HK.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

[Obelisk 站點](https://meiyongai.github.io/Obelisk/)從專案內的 Markdown 和截圖生成靜態 HTML，導航與資源使用相對地址。建置目錄為 `build/pages/`，僅用於預覽和釋出，無需提交。

## 在 Windows 上預覽

在 Obelisk 倉庫根目錄使用 Python 3.10 或更高版本的專案虛擬環境。以下命令使用 `uv` 安裝站點依賴。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt
.\.venv\Scripts\python.exe site/build.py
.\.venv\Scripts\python.exe -m http.server 4367 --bind 127.0.0.1 --directory build/pages
```

開啟 [本地預覽](http://127.0.0.1:4367/)。修改原始檔後重新執行建置命令並重新整理瀏覽器。停止預覽時按 `Ctrl+C`。

## 更新內容

| 位置 | 內容 |
| --- | --- |
| [templates](templates/) 和 [assets](assets/) | 首頁、導航、截圖圖庫、閱讀頁、主題和互動 |
| [build.py](build.py) | `DOCS` 指定文章和地址，`SHOTS` 指定截圖檔案順序，`DOWNLOADS` 和 `BUNDLE` 指定下載檔案和 Skill 壓縮包內容 |
| [docs](../docs/) | 使用者教程、杖法設定檔及圖片。文章使用倉庫相對連結，建置時自動轉換為頁面或下載地址 |
| [CHANGELOG.md](../CHANGELOG.md) | 按釋出日期倒序記錄變化。首頁下載按鈕使用首個正式版 APK 連結 |
| [obelisk-battle-config](../skills/obelisk-battle-config/) | 可下載的 Skill、動作詞表、設定檔樣例和結構檢查指令碼 |

釋出圖片前請檢查是否含有真實帳號、私信或其他個人資訊。建置指令碼只讀取選定的頁面、引用的圖片和下載檔案。建置過程不會複製整個 `docs` 或 `build` 目錄。

## 同步各語言

[客戶端語言清單](../app/src/main/res/xml/locales_config.xml)與 `LANGUAGES`、[介面文案](locales/) 的檔名必須一致。簡體中文沿用根路徑，其他語言以 `zh-TW/`、`zh-HK/`、`en/`、`ja/`、`ko/` 開頭。每種語言生成 9 頁，語言選單指向同一頁面。

- 各語言入口是倉庫根目錄和 `site/` 下的 `README.<语言>.md`，文件索引為 `docs/<语言>/README.md`。簡體中文保留原檔名。
- 每個翻譯目錄包含 `quick-start.md`、`battle.md`、`configs.md`、`staff.md`、`ai-guide.md`、`format.md` 和 `CHANGELOG.md`。所有更新日誌使用同一個正式版 APK 下載地址。
- 更新 `SKILL.md`、`openai.yaml` 和 `messages.json` 時保持動作名、JSON 欄位及佔位符一致。建置時用各語言的說明、參考文件與提示打包，再用解壓後的指令碼逐一檢查所有下載檔案。
- 截圖放在 `docs/images/<locale>/`。每套 14 張，與簡體中文版同名。`rule-canvas-zh.png` 的檔名固定，圖片內容使用對應語言。檢查畫廊、主頁和教程的圖片是否一致。

## 更新客戶端截圖

在專案根目錄執行 [capture.py](capture.py)。準備一個已解鎖、未登入帳號的 Android SDK 測試模擬器。站點使用 1080 × 2400 豎屏原圖，建議設定 420 dpi、預設字號和深色主題。用 `adb devices` 確認模擬器序列號。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt Pillow
.\.venv\Scripts\python.exe site/capture.py emulator-5554
```

指令碼採集簡體中文介面，將本地除錯包和測試包安裝到指定模擬器。儀器測試使用模擬行情、離線戰鬥資料和站點提供的四份設定檔。每次執行會生成獨立的 `build/docs…/` 目錄，其中有原圖、`run.log` 和 `images/`。測試透過後，檢查本批次 `images/` 內的 14 張圖，確認文字、主題、彈窗和個人資訊無誤，再把它們複製到 `docs/images/` 並重新建置站點。README、主頁、畫廊和教程共用這些圖片。站點按圖片內容更新快取版本。

`docs/images/` 只存放已審核的正式截圖。更新前先將舊圖按批次封存到儲存庫外，原圖和待審圖保留在 `build/`。建置時會檢查各語言的截圖清單和引用路徑。

核對六種語言的截圖與目前用戶端一致後，執行 `site/build.py --approve-screenshots`，將 [SHA-256 清單](screenshots.json) 與圖片一起提交。平常建置時不加此參數，以免誤用同名舊圖。

## 驗證範例

建置站點時會自動執行 Skill 結構檢查。修改設定檔、動作詞表或客戶端解析邏輯後，請在專案根目錄執行原生匯入測試。

```powershell
.\gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest"
```

測試覆蓋四份範例的匯入與再次匯出、動作表和兩個入門場景的回合決策。可選測試 `checkSelectedFile` 只在設定了 `OBELISK_CONFIG_FILE` 時執行。驗證其他檔案可參照 [Skill 說明](../skills/obelisk-battle-config/SKILL.md)。

## 釋出至 GitHub Pages

1. 在 `app/build.gradle.kts` 中更新 `releaseVersion`。主版本、次版本與修訂號各為 0 到 999 的整數，不補前導零。Gradle 會自動產生 `versionCode`。例如，釋出 `1.0.0` 時使用標籤 `v1.0.0`，並在六份更新紀錄頂端加入 `Obelisk-1.0.0.apk` 的下載連結。
2. 將站點、工作流、文件及其依賴的圖片和設定檔檔案一起提交到 `main`。釋出前確認對應客戶端功能也已提交。
3. 在 **Actions → Obelisk Pages** 檢視[工作流](../.github/workflows/pages.yml)。它在乾淨的執行環境中建置，只上傳 `build/pages/`。也可以透過 **Run workflow** 手動執行。
4. 在 GitHub Releases 釋出對應的正式簽名 APK 和 SHA-256 校驗檔案。開啟 `github-pages` 部署任務返回的地址，檢查首頁下載、截圖、文件和 Skill 壓縮包。

## GitHub Release

在六份更新紀錄的首個版本標題下，將同版本的 APK 與標籤連結寫在同一行。依「新增與改進」「問題修正」分組，每項以粗體模組名稱開頭。建置網站時，[發行範本](templates/release.md.j2) 會將簡體中文正文、下載表格與六種語言的更新紀錄連結寫入 `build/release-v1.0.0.md`。以 `v1.0.0` 為標題，發行時用 `--notes-file` 指定該檔案。
