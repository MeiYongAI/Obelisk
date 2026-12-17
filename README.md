<p align="center">
  <img src="site/assets/obelisk.svg" alt="" width="88" height="88">
</p>
<h1 align="center">Obelisk</h1>
<p align="center">HentaiVerse 非官方 Android 客户端</p>
<p align="center"><strong>简体中文</strong> · <a href="README.zh-TW.md">繁體中文（台灣）</a> · <a href="README.zh-HK.md">繁體中文（香港）</a> · <a href="README.en.md">English</a> · <a href="README.ja.md">日本語</a> · <a href="README.ko.md">한국어</a></p>
<p align="center">
  <a href="https://meiyongai.github.io/Obelisk/">主页</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/releases/latest">下载 Android 版</a> ·
  <a href="https://meiyongai.github.io/Obelisk/screenshots/">功能截图</a> ·
  <a href="docs/快速开始.md">快速开始</a> ·
  <a href="docs/战斗配置入门.md">创建战斗配置</a> ·
  <a href="docs/配置库.md">战斗配置库</a> ·
  <a href="docs/AI配置助手.md">AI Skill</a> ·
  <a href="CHANGELOG.md">更新日志</a> ·
  <a href="https://github.com/MeiYongAI/Obelisk/issues/new/choose">反馈问题</a>
</p>

Obelisk 用 Kotlin 和 Jetpack Compose 为手机和平板提供原生界面。你可以在永久区和异世界之间切换，管理角色、装备与物品，在战斗中手动选择动作，或按自己编排的规则执行当前轮次。

<p align="center">
  <img src="docs/images/battle-start.webp" alt="战前检查" width="23%">
  <img src="docs/images/battle.webp" alt="战斗全景" width="23%">
  <img src="docs/images/report.webp" alt="战斗结算" width="23%">
  <img src="docs/images/battle-history.webp" alt="战斗统计" width="23%">
</p>

## 开始使用

从 [GitHub Releases](https://github.com/MeiYongAI/Obelisk/releases/latest) 下载最新的 APK，在 Android 8.0（API 26）或更高版本的手机或平板上打开安装包。

1. 登录后在顶部选择世界。通过 **角色**、**集市** 和 **战斗** 进入相应页面。
2. 打开 **设置 → 战斗 → 战斗配置**，新建配置，或导入[低血喝药示例](skills/obelisk-battle-config/assets/starter.obelisk.json)。在 GitHub 打开文件后，使用 **Download raw file** 保存原始 JSON。
3. 核对规则顺序和可用资源，点 **应用**。默认每轮点 **自动** 启动。在 **设置 → 战斗** 开启 **人脸触发自动战斗** 后，从首轮起，前摄每轮检测到一张人脸就立即启动。遇到验证请自行作答。

## [文档与示例](docs/README.md)

| 你想做什么 | 从这里开始 |
| --- | --- |
| 安装、登录、设置网络和后台控制 | [快速开始](docs/快速开始.md) |
| 在手机上搭建条件和动作，按人格、套装与场景匹配 | [战斗配置入门](docs/战斗配置入门.md) |
| 参考实际配置，调整常用法术与目标优先级 | [永久区杖法示例](docs/永久区杖法通用.md) |
| 让 AI 生成或修改可导入的文件 | [使用 AI Skill](docs/AI配置助手.md) · [下载 Skill](https://meiyongai.github.io/Obelisk/downloads/obelisk-battle-config.zip) · [Skill 源码](skills/obelisk-battle-config/) |
| 查阅 JSON 字段、表达式和动作名称 | [文件格式](skills/obelisk-battle-config/references/format.md) · [动作表](skills/obelisk-battle-config/references/actions.json) |

## 本地开发

在 Windows 上准备 JDK 17 或更高版本和 Android SDK Platform 37，用 Android Studio 打开仓库根目录，或在 PowerShell 运行以下命令。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
```

调试版 APK 位于 `app/build/outputs/apk/debug/`。界面源码位于 [mobile](app/src/main/java/com/mitahv/mobile/)，页面解析、网络请求和战斗规则位于 [data](app/src/main/java/com/mitahv/mobile/data/)。[本地测试](app/src/test/)包含脱敏页面样本和配置导入测试。维护站点请参阅 [Pages 构建与发布](site/README.md)。

提交问题或改动前，请移除账号信息、Cookie、设备日志中的隐私数据和本机 SDK 路径。游戏页面与可执行操作取决于服务端返回的内容。

## 项目声明

Obelisk 与 E-Hentai、HentaiVerse 无隶属关系，未获得其背书或支持。仓库尚未附带许可证，当前未授予再分发或复用本项目的许可。
