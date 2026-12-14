# 战斗配置文件格式

一份 `.obelisk.json` 文件只包含一个配置。使用 UTF-8，最大 1 MiB（1,048,576 字节）。在 [入门配置](../assets/starter.obelisk.json) 上修改时，保留所有必填字段。文件内的英文标识区分大小写。

## 文件和标签

根对象包含 `format`、`version`、`program`。`format` 固定为 `obelisk-battle-program`。全部规则启用时写整数 `5`，只要有停用规则就写 `6`。版本 5 可省略 `enabled`，不能写 `false`。版本 6 每条都要写布尔值 `enabled`。建议始终显式写出。

`program` 的 `name` 去掉首尾空白后必须非空。三个标签字段都是非空、无重复的字符串数组。

| 字段 | 允许值 |
| --- | --- |
| `worldTags` | `Persistent` 永久区、`Isekai` 异世界 |
| `buildTags` | `OneHanded` 单手、`TwoHanded` 双手、`DualWield` 双持、`Niten` 二天一流、`Staff` 杖法、`Unarmed` 徒手，以及 `OneHandedMage`、`TwoHandedMage`、`DualWieldMage`、`NitenMage` 四种战法 |
| `sceneTags` | `General` 通用，或从 `Arena` 竞技场、`Battle1000` 压榨界、`Item` 道具界、`Tower` 塔楼、`Colosseum` 浴血擂台、`Encounter` 遭遇战中选择 |

`General` 只能单独出现。标签用于描述配置，自动匹配由用户在应用中设置。文件不需要本机 `id`、画布 `layout`、账号、人格或套装绑定。未使用共用设置时 `variables` 写 `{}`。`blocks` 为按优先级排列的数组，空数组可保存但不能应用。

## 每条规则的字段

| 字段 | 写法和含义 |
| --- | --- |
| `enabled` | `true` 参与判断，`false` 保留但跳过。 |
| `conditions` | 三元组组成的数组，全部满足才通过。无阈值时写 `[]`。 |
| `move`、`choice` | 动作类型和名称，见下表。即使名称为空也要有 `choice`。 |
| `aim` | `First` 首个敌人、`Last` 末位敌人、`Lowest` 已知生命比例最低者。对自身动作写 `First`。 |
| `group` | 共用设置的键。未分组写空字符串。 |
| `when` | 以玩家为上下文的表达式字符串，无额外限制时写 `"true"`。与 `conditions` 同时生效。 |
| `scores` | 目标排序表达式字符串数组。`[]` 使用 `aim`。有评分时按数组顺序逐项比较，首个不同项取较大值，平分保留先出现的敌人。 |
| `reason` | `Wait` 显示的提示文字，其他情况写空字符串。 |

可选字段有 `target`（对每个敌人求值的筛选表达式）、`scope`（某个流派标识）和 `scene`（具体场景标识）。没有限制时省略这三个字段。若要限制世界，在 `when` 使用 `world("Persistent")`。`General` 不代表规则中的任意场景。

阈值如 `[["Health", "Below", 40], ["Enemies", "AtLeast", 2]]`，表示生命低于 40% 且可选敌人至少两个。`Below` 严格小于，`AtLeast` 大于等于。`Health`、`Mana`、`Spirit`、`Charge` 使用 0 到 100 的整数百分比，`Enemies` 和 `Round` 使用非负整数。读数未知时该阈值不通过。

## 动作名称

| `move` | 可用的 `choice` |
| --- | --- |
| `Attack`、`Defend`、`Focus`、`Spirit`、`Wait` | 空字符串 `""`。依次为攻击、防御、专注、切换灵动架势、等待手动操作。 |
| `Item` | 例如 `Health Potion`、`Mana Draught`、`Spirit Gem`。 |
| `Skill` | 例如 `Shield Bash`、`Great Cleave`、`Scan`、`Flee`。 |
| `Spell` | 例如对自身的 `Cure`、`Regen`，对敌人的 `Imperil`、`Elemental tier 3`。 |

生成前查阅 [完整动作名称表](actions.json)，按 `move` 选择对应数组中的一个字符串。`Attack`、除 `Flee` 外的技能和对敌法术才需要目标。`Elemental tier 1` 至 `3` 依赖当前装备的最高法伤元素。动作不可用或找不到目标会继续向下判断，`Wait` 则直接交还当前回合。全部规则未命中时不会提交动作。

## 表达式和目标

每个表达式最多 256 个词法单元，解析递归深度最多 40 层。数值 0 为假，非零为真。使用 `and`、`or`、`not`、`==`、`!=`、`<`、`<=`、`>`、`>=`，以及 `+`、`-`、`*`、`/`、`%` 和括号。字符串参数使用双引号，嵌入 JSON 时要转义。以下是三个独立字段的组合示例。

```json
{
  "when": "mp >= 25 and scene(\"Arena\")",
  "target": "known(targetHP) and targetHP > 0",
  "scores": ["boss", "-targetHP"]
}
```

魔力至少 25% 且在竞技场时，优先选首领，再选生命比例较低的敌人。任何一项评分未知都会排除该目标。玩家条件用 `hp`，敌人条件用 `targetHP`，两者不能互换。

- 玩家百分比有 `hp`、`mp`、`sp`、`oc`。绝对值有 `health`、`mana`、`spirit` 及 `maxHealth`、`maxMana`、`maxSpirit`。`stance` 表示灵动架势是否开启。
- `alive` 统计可选敌人，`enemies` 统计全部敌人。`round` 是当前轮次，`rounds` 是总轮数，`left` 是后续轮数。`slot`、`targetHP`、`targetMP`、`targetSP`、`boss`、`effect("Imperiled")` 需要敌人上下文。玩家条件可以用 `count(boss) > 0`。
- `ready("Cure")` 查动作是否可用，`cooldown("Cure")` 读取冷却。`buff("Regen")` 和 `effect("Imperiled")` 返回剩余回合，未发现效果返回 -1，永久或自动施法效果返回 9999，无法识别的持续时间为未知。检测缺少增益可写 `buff("Regen") < 0`。
- `known(x)` 检查读数是否已知，`default(x, y)` 在未知时取 `y`，`between(x, a, b)` 包含两端，`if(test, yes, no)` 按条件取值。只有条件值已知且非零时规则才通过。需要区别“未知”和零时，先检查 `known`。

## 共用设置

下例是 `program.variables` 的完整值。`group` 为 `""` 的规则可直接把 `when` 写成 `"需要治疗"`。

```json
{
  "": {
    "values": [{"scope": "let", "name": "需要治疗", "value": "hp <= 40"}],
    "guards": ["known(hp)"]
  }
}
```

每组都要有 `values` 和 `guards` 两个数组。组内变量按顺序定义，名称以字母或下划线开头，后续可以有数字。支持汉字，不能重名或覆盖内置字段和逻辑关键字。普通引用只能使用已定义的变量。任一 `guards` 表达式不通过，该组所有规则都会跳过，包括组内无条件攻击。

`let` 在本次决策中求值。`wave` 在本轮保留状态，`fight` 可跨轮保留到本场战斗结束，`slotvar` 按敌人分别保留本轮状态。`prior("变量名")` 只读有状态变量，第一次读可能为未知。例如用 `default(prior("上次生命"), hp)` 显式处理缺失的历史读数。
