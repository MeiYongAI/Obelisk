# 构建和发布 Obelisk Pages

[简体中文](README.md) · [繁體中文（台灣）](README.zh-TW.md) · [繁體中文（香港）](README.zh-HK.md) · [English](README.en.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

[Obelisk 站点](https://meiyongai.github.io/Obelisk/)从项目内的 Markdown 和截图生成静态 HTML，导航与资源使用相对地址。构建目录为 `build/pages/`，仅用于预览和发布，无需提交。

## 在 Windows 上预览

在 Obelisk 仓库根目录使用 Python 3.10 或更高版本的项目虚拟环境。以下命令使用 `uv` 安装站点依赖。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt
.\.venv\Scripts\python.exe site/build.py
.\.venv\Scripts\python.exe -m http.server 4367 --bind 127.0.0.1 --directory build/pages
```

打开 [本地预览](http://127.0.0.1:4367/)。修改源文件后重新运行构建命令并刷新浏览器。停止预览时按 `Ctrl+C`。

## 更新内容

| 位置 | 内容 |
| --- | --- |
| [templates](templates/) 和 [assets](assets/) | 首页、导航、截图画廊、阅读页、主题和交互 |
| [build.py](build.py) | `DOCS` 指定文章和地址，`SHOTS` 指定截图文件顺序，`DOWNLOADS` 和 `BUNDLE` 指定下载文件和 Skill 压缩包内容 |
| [docs](../docs/) | 用户教程、杖法配置及图片。文章使用仓库相对链接，构建时自动转换为页面或下载地址 |
| [CHANGELOG.md](../CHANGELOG.md) | 按发布日期倒序记录变化。首页下载按钮使用首个正式版 APK 链接 |
| [obelisk-battle-config](../skills/obelisk-battle-config/) | 可下载的 Skill、动作词表、配置样例和结构检查脚本 |

发布图片前请检查是否含有真实账号、私信或其他个人信息。构建脚本只读取选定的页面、引用的图片和下载文件。构建过程不会复制整个 `docs` 或 `build` 目录。

## 同步各语言

[客户端语言清单](../app/src/main/res/xml/locales_config.xml)与 `LANGUAGES`、[界面文案](locales/) 的文件名必须一致。简体中文沿用根路径，其他语言以 `zh-TW/`、`zh-HK/`、`en/`、`ja/`、`ko/` 开头。每种语言生成 9 页，语言菜单指向同一页面。

- 各语言入口是仓库根目录和 `site/` 下的 `README.<语言>.md`，文档索引为 `docs/<语言>/README.md`。简体中文保留原文件名。
- 每个翻译目录包含 `quick-start.md`、`battle.md`、`configs.md`、`staff.md`、`ai-guide.md`、`format.md` 和 `CHANGELOG.md`。所有更新日志使用同一个正式版 APK 下载地址。
- 更新 `SKILL.md`、`openai.yaml` 和 `messages.json` 时保持动作名、JSON 字段及占位符一致。构建时用各语言的说明、参考文档与提示打包，再用解压后的脚本逐一检查所有下载配置。
- 截图放在 `docs/images/<locale>/`。每套 14 张，与简体中文版同名。`rule-canvas-zh.png` 的文件名固定，图片内容使用对应语言。检查画廊、主页和教程的图片是否一致。

## 更新客户端截图

在项目根目录运行 [capture.py](capture.py)。准备一个已解锁、未登录账号的 Android SDK 测试模拟器。站点使用 1080 × 2400 竖屏原图，建议设置 420 dpi、默认字号和深色主题。用 `adb devices` 确认模拟器序列号。

```powershell
uv pip install --python .\.venv\Scripts\python.exe -r site/requirements.txt Pillow
.\.venv\Scripts\python.exe site/capture.py emulator-5554
```

脚本采集简体中文界面，将本地调试包和测试包安装到指定模拟器。仪器测试使用模拟行情、离线战斗数据和站点提供的四份配置。每次运行会生成独立的 `build/docs…/` 目录，其中有原图、`run.log` 和 `images/`。测试通过后，检查本批次 `images/` 内的 14 张图，确认文字、主题、弹窗和个人信息无误，再把它们复制到 `docs/images/` 并重新构建站点。README、主页、画廊和教程共用这些图片。站点按图片内容更新缓存版本。

`docs/images/` 只放已审核的正式截图。更新前将旧图按批次归档到仓库外，原图和待审图保留在 `build/`。构建时会检查各语言的截图清单和引用路径。

核对六种语言的截图与当前客户端一致后，运行 `site/build.py --approve-screenshots`，将 [SHA-256 清单](screenshots.json) 与图片一起提交。日常构建不加此参数，即使文件名相同，未经审核的替换也会被拦截。

## 验证示例

构建站点时会自动运行 Skill 结构检查。修改配置、动作词表或客户端解析逻辑后，请在项目根目录运行原生导入测试。

```powershell
.\gradlew.bat testDebugUnitTest --tests "*.DocumentedProgramsTest"
```

测试覆盖四份示例的导入与再次导出、动作表和两个入门场景的回合决策。可选测试 `checkSelectedFile` 只在设置了 `OBELISK_CONFIG_FILE` 时运行。验证其他文件可参照 [Skill 说明](../skills/obelisk-battle-config/SKILL.md)。

## 发布至 GitHub Pages

1. 在 `app/build.gradle.kts` 中更新 `releaseVersion`。三个数字分别表示主版本、次版本和修订号，每段取值为 0 到 999，不写前导零。Gradle 自动生成 `versionCode`。例如，发布 `1.0.0` 时使用标签 `v1.0.0`，在六份更新日志顶部加入 `Obelisk-1.0.0.apk` 的下载链接。
2. 将站点、工作流、文档及其依赖的图片和配置文件一起提交到 `main`。发布前确认对应客户端功能也已提交。
3. 在 **Actions → Obelisk Pages** 查看[工作流](../.github/workflows/pages.yml)。它在干净的运行环境中构建，只上传 `build/pages/`。也可以通过 **Run workflow** 手动运行。
4. 在 GitHub Releases 发布对应的正式签名 APK 和 SHA-256 校验文件。打开 `github-pages` 部署任务返回的地址，检查首页下载、截图、文档和 Skill 压缩包。

## GitHub Release

在六份更新日志的首个版本标题下，将同版本的 APK 和标签链接写在一行。按「新增与改进」「问题修复」分组，每条以粗体模块名开头。构建站点时，[发布模板](templates/release.md.j2) 会将简体中文正文、下载表格和六种语言的日志链接写入 `build/release-v1.0.0.md`。以 `v1.0.0` 为标题，发布时用 `--notes-file` 指定该文件。
