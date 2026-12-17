# 更新日志

从 `1.0.0` 起，版本号依次表示主版本、次版本和修订号。[查看所有版本](https://github.com/MeiYongAI/Obelisk/releases)

## 1.0.4 · 战前检查、战斗统计与双世界备份

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.4/Obelisk-1.0.4.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.4)

### 新增与改进

- **战前检查** 打开挑战的「开始」窗口就能查看药品库存和装备状态，直接买药、修理装备，确认后再开战。

- **战斗统计** 统计改为独立页面。按日期和战斗模式筛选，查看精力消耗、分类掉落和单场详情，可删除单场记录或筛选结果。

- **战斗日志** 设置中可开启日志保存。实时日志和已保存的日志都能导出为 TXT。道具显示图标，装备名称按品质着色。

- **备份与恢复** 在同一页面管理两个世界的战斗记录、配置与绑定、怪物礼物和显示偏好。支持本地 JSON 和 WebDAV，恢复前可预览内容。

- **站点测速** 点击「访问站点」旁的「测速」，以毫秒和颜色查看延迟。

### 问题修复

- **遭遇战** 修复遭遇战未计入统计、结束后没有结算页的问题。点击「返回」可回到进入遭遇战前的页面。提醒通知改用铃铛图标。

- **显示与翻译** 修复统计页底部被手势导航区域截断、打开带日志的详情时页面跳动的问题。补全水晶、灵魂碎片、装备损坏和部分招架等中文翻译，统一装备名称和配色。小马示例改用矢量图，改善暗色模式下的边缘锯齿。

## 1.0.3 · 战斗回合衔接与悬浮窗修复

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.3/Obelisk-1.0.3.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.3)

### 新增与改进

- **回合衔接** 加快战斗结果处理，减少怪物状态条刷新时的重复布局，让连续出招更流畅。

### 问题修复

- **战斗悬浮窗** 修复悬浮窗重复显示的问题。点击全屏返回 Obelisk 时，悬浮窗会消失。再次切到其他应用时，才会在上次的位置显示一个可拖动的悬浮窗。

## 1.0.2 · 战斗界面与人脸触发自动战斗

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.2/Obelisk-1.0.2.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.2)

### 新增与改进

- **战斗界面** 怪物卡片同时显示生命、魔力和灵力。状态效果出现或消失时卡片高度保持不变，人脸检测进度和取消按钮移至顶栏。
- **人脸触发自动战斗** 在「设置 → 战斗」中开启后，从首轮起，每轮前置相机检测到一张人脸就会启动自动战斗。后台检测需单独开启。两项默认关闭，画面不会保存或上传。

### 问题修复

- **冷却显示** 修复换轮后技能、法术和道具的剩余冷却消失的问题。快捷栏和操作面板会接着倒数，换轮本身不扣回合。

## 1.0.1 · 遭遇战与黎明事件检测修复

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.1/Obelisk-1.0.1.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.1)

### 新增与改进

- **登录提示** 检测遭遇战时，如果 E-Hentai 要求重新登录，应用会明确提示。

### 问题修复

- **遭遇战** 修复冷却结束后仍可能检测不到遭遇战的问题，改进对不同格式战斗入口链接的识别。
- **黎明** 修复首次加载新闻页未显示事件时可能漏掉黎明的问题。

## 1.0.0 · 装备升级模拟与战斗改进

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v1.0.0/Obelisk-1.0.0.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v1.0.0)

> **升级提示** 使用日期版的用户请手动下载 APK 覆盖安装，无需卸载。

### 新增与改进

- **装备** 模拟升级和更换护符，查看属性变化、材料用量、费用和预计伤害。
- **分享** 装备名分段着色，可复制普通链接或 HVUT 格式的论坛链接。
- **战斗** 怪物边框和编号沿用网页标记色，方便区分目标。
- **小马验证** 支持旋转、缩放图片，调节对比度和锐化程度。

### 问题修复

- **遭遇战** 修复部分弹窗链接无法识别，导致漏报的问题。
- **属性** 修复角色加点表单和装备属性读取不完整的问题。

## 2026.12.16 · 战斗修复与性能优化

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.16/Obelisk-2026.12.16.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.16)

- 修复仅剩第 10 只怪物时无法选中目标、战斗卡住的问题。
- 「技能 → 研习」可同时加载多个分类，减少等待时间。
- 切换「标准」「鲜艳」「柔和」配色风格时，界面响应更快。

## 2026.12.15 · 首个正式版

[下载 Android 安装包](https://github.com/MeiYongAI/Obelisk/releases/download/v2026.12.15/Obelisk-2026.12.15.apk) · [发行说明与校验文件](https://github.com/MeiYongAI/Obelisk/releases/tag/v2026.12.15)

- 支持在应用内下载并校验新版本，安装前由 Android 请求确认。
- [下载 JPX 默认配置与异世界双手策略](docs/配置库.md)
- **角色和集市** 支持在永久区和异世界间切换，管理属性、技能和装备，查看市场订单。
- **战斗配置** 可以在节点画布上连接条件、逻辑与动作，调整优先级，单独停用规则，按人格、装备套装和场景匹配配置。
- **战斗过程** 可通过通知与悬浮窗控制当前轮次。战斗结束后可查看伤害、回合和收支统计。
- **外观与语言** 支持调整主题颜色、导航栏和深色模式，并提供简体中文、繁体中文、英语、日语和韩语界面。
- **文档与工具** 提供[配置创建教程](docs/战斗配置入门.md)、[杖法示例](docs/永久区杖法通用.md)及[生成配置的 AI Skill](docs/AI配置助手.md)。

## 2026 年 11 月 26 日

- 缩短游戏页面间的切换等待时间，刷新过程中或读取失败后仍可继续导航。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/94752b8)

## 2026 年 11 月 24 日

- 调整法术目标选择，减少自动回合的等待时间。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/074244d)
- 战斗轮次可在当前页面更新，减少重新加载。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/d702aed)

## 2026 年 11 月 23 日

- 简化手机上的技能分类浏览、解锁和升级操作。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/d728824)
- 可从底部导航直接打开页面选择器。[查看提交](https://github.com/MeiYongAI/Obelisk/commit/07f2024)
