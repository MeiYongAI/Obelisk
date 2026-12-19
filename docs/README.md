# Obelisk 文档

[简体中文](README.md) · [繁體中文（台灣）](zh-TW/README.md) · [繁體中文（香港）](zh-HK/README.md) · [English](en/README.md) · [日本語](ja/README.md) · [한국어](ko/README.md)

第一次使用时，先读[快速开始](快速开始.md)，再按[节点画布教程](战斗配置入门.md)完成一次配置。需要生成文件时，可以查看 [AI 配置助手](AI配置助手.md)和[配置文件格式](../skills/obelisk-battle-config/references/format.md)。

[下载 JPX 默认配置、双手锤通用配置和异世界压榨界配置](配置库.md)

## 示例配置

在 GitHub 打开 JSON 文件后，选择 **Download raw file**，再从 **设置 → 战斗 → 战斗配置 → 导入** 打开下载的文件。

| 示例 | 规则数 | 主要区别 |
| --- | ---: | --- |
| [永久区单手入门](../skills/obelisk-battle-config/assets/starter.obelisk.json) | 2 | 低血喝药，药水不可用时继续攻击 |
| [竞技场单手](../skills/obelisk-battle-config/assets/arena.obelisk.json) | 4 | 低血且药水不可用时交还手动操作，生命读数未知时也等待 |
| [永久区杖法通用](永久区杖法通用.obelisk.json) | 32 | 根据法伤选择元素和法术阶数 |
| [永久区杖法进阶](永久区杖法进阶.obelisk.json) | 66 | 根据场景、首领状态和目标评分调整动作 |

[杖法配置说明](永久区杖法通用.md)介绍了如何调整治疗阈值和输出顺序。配置仅描述决策，技能、库存和冷却以当前角色和实际战斗页面为准。

## 项目资料

[更新日志](../CHANGELOG.md) · [站点维护与发布](../site/README.md) · [项目首页](../README.md)
