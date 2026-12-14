# 用 AI 创建战斗配置

Obelisk 的 AI Skill 是一组给 AI 助手读取的说明、示例和检查工具。你描述角色和战斗策略，AI 生成 `.obelisk.json` 文件，最后由你在 Obelisk 中检查并导入。整个过程无需向 AI 提供账号、密码、Cookie 或游戏页面。

## 获取 Skill

打开 [obelisk-battle-config 技能目录](../skills/obelisk-battle-config/)。在文档站上点击此链接可直接下载 ZIP。使用仓库源码时，复制完整的 `skills/obelisk-battle-config/` 目录即可。

- **支持 Skill 的助手** 可以将解压后的 `obelisk-battle-config` 整个目录放入助手的技能目录。保留 `SKILL.md`、`references`、`assets`、`scripts` 和 `agents` 的相对位置，重新加载技能后按名称调用。
- **支持文件上传的助手** 可以一起上传 `SKILL.md`、`references/format.md`、`references/actions.json` 和 `assets/starter.obelisk.json`，要求助手遵照这些文件生成配置。如果要修改已有配置，再附上自己导出的 JSON。

## 复制这段需求试试

```text
请用 $obelisk-battle-config 创建一份 Obelisk 战斗配置。
我在永久区玩单手，适用场景是竞技场，已经装备生命药水。
生命低于 40% 时先尝试喝生命药水，药水不可用时等待手动操作。
生命正好 40% 或更高时，攻击生命比例最低的敌人。
生命读数未知时也等待手动操作。不要使用其他道具或法术。
请给我完整的 .obelisk.json 文件，并说明哪些检查实际通过了。
```

把世界、流派、场景和可用资源换成自己的实际情况。写清阈值是否包含等号、动作不可用时怎么办、优先攻击谁。若助手只返回代码块，复制其中的 JSON 保存为 UTF-8 文件，不要包含代码围栏或额外说明。

## 检查生成的配置

[下载这段需求的参考配置](../skills/obelisk-battle-config/assets/arena.obelisk.json)，可以对照四条规则的判断结果。

| 生命与资源 | 预期动作 |
| --- | --- |
| 生命未知 | 等待手动操作 |
| 生命 39%，药水可用 | 喝生命药水 |
| 生命 39%，药水冷却 | 等待手动操作 |
| 生命 40% 或以上 | 攻击已知生命比例最低的敌人 |

确认文件中只有一份配置。按优先级检查每条规则，特别注意无条件攻击是否排在治疗和等待动作之后。示例要求在生命读数未知时等待，此时单独设置「低于 40%」无法满足要求。

如果电脑上有 Python 3.10 或更高版本，可在解压后的技能目录中运行检查脚本。下面的 `my.obelisk.json` 替换为实际文件路径。

```powershell
python scripts/check.py my.obelisk.json
```

脚本只检查文件结构、标签、阈值和动作名称。表达式语法由客户端在导入时检查。导入成功后还需要核对角色是否拥有相应的道具、法术和技能。详细字段见[战斗配置文件格式](../skills/obelisk-battle-config/references/format.md)。

## 在手机上导入

1. 进入对应世界，打开 **设置 → 战斗 → 战斗配置 → 导入**，选择生成的 `.obelisk.json` 文件。
2. 点配置名称，打开 **规则顺序**，检查低血、药水冷却和生命未知时会执行的动作。若需要调整，可在[节点画布](战斗配置入门.md)中编辑并保存。
3. 点 **应用** 或设置 **自动匹配**，回到战斗页点 **自动**。每一轮都由你手动启动。

若提示文件无效，先检查它是否误存成网页或包含 Markdown 标记，再让 AI 对照动作表、版本和表达式逐项修改。不要把整个 Skill 压缩包导入 Obelisk。
