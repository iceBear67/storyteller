# 深入状态系统

上一章我们在酒馆剧本里用 `set`、`add` 和 `(quest_tavern_intro)` 让老板记住了玩家。这一章系统展开 Storyteller 的**状态系统**，带你掌握它的作用域、数据类型、条件判断与多阶段任务写法。

## 状态系统概述

Storyteller 内置了一套直接随世界存档保存的键值存储系统。相比原版计分板只能存整数，状态系统支持：

- **布尔值**（`true` / `false`）：适合开关、是否见过某人、是否开启机关；
- **数值**（整数与小数）：适合金币、好感度、任务阶段号；
- **文本**：适合阵营名、玩家称号、选择的分支名；
- **列表**：适合收集到的线索、已解锁的传送点（在 JS 脚本函数中还支持嵌套对象）。

所有写入的状态都会自动持久化到世界存档中（`data/storyteller/`），玩家下线或服务器重启后依然保留；执行 `/reload` 或无参数的 `/st reset` 也**不会**清除你写入的普通状态。测试时如需清理状态，可使用管理员命令 `/st reset player`、`/st reset global` 或 `/st reset all`。

## 玩家状态 vs 全局状态

状态分为两层作用域：

| 作用域 | 写入示例 | 读取示例 | 适用场景 |
| --- | --- | --- | --- |
| **玩家状态**（默认） | `set coins 50` | `get coins` / `coins` | 个人任务进度、好感度、个人线索、看过的开场白 |
| **全局状态**（加 `global`） | `set global world_gate_open true` | `get global world_gate_open` / `global.world_gate_open` | 全服城门开关、世界 Boss 状态、全服累计通关次数 |

- **读取回退规则**：不写 `global` 读取一个键时（包括条件表达式与 `get`/`size`），优先查找当前玩家状态，找不到再回退查找全局状态；同名时玩家状态优先。
- **写入隔离规则**：不写 `global` 的写入和删除只作用于当前玩家状态。
- 为了避免同名遮蔽带来困惑，建议给全局键统一加 `world_` 前缀，或在条件中显式写 `global.xxx`。

## 完整状态命令速查

在对话脚本、触发实体与物品交互中可直接写短名；在聊天栏或原版命令方块中需加 `/state ` 前缀：

```dialog
[set coins 100]               # 写入或覆盖值（文本含空格建议加引号）
[add coins 25]                # 数值相加 -> 125
[sub coins 10]                # 数值相减 -> 115
[del temp_flag]               # 删除键（不存在时忽略）
```

### 列表操作

对一个尚不存在的键执行 `add`，会自动创建一个列表并追加元素：

```dialog
[add clues "破损的信"]        # 创建列表 ["破损的信"]
[add clues "生锈的钥匙"]      # 追加 -> ["破损的信", "生锈的钥匙"]
[sub clues "破损的信"]        # 删除首个匹配元素 -> ["生锈的钥匙"]
```

在台词里用 `$get coins$` 输出值，用 `$size clues$` 输出列表元素个数。

## 条件表达式与 `check`

### 常用条件写法

动作行开头的 `(条件)` 支持常见的比较与逻辑组合：

| 目的 | 写法 |
| --- | --- |
| 尚未设置过该键 | `quest_lighthouse == null` |
| 等于 / 不等于 | `quest_lighthouse == 1`、`faction != "shadow"` |
| 数值比较 | `coins >= 50`、`level < 10` |
| 同时满足（且） | `coins >= 50 && !bought_sword` |
| 满足其一（或） | `is_hero || coins >= 100` |
| 列表包含某项 | `(clues ?? []).includes("生锈的钥匙")` |

::: tip 用 `??` 给未设置的键提供默认值
键还没创建时它的值是空的（`undefined`），直接写 `clues.includes(...)` 会报错并暂停对话。用 `??` 可以在键为空时提供默认值：`(clues ?? []).includes("生锈的钥匙")` 会把未创建的列表当作空列表 `[]` 处理（等价于 `clues != null && clues.includes("生锈的钥匙")`），总是安全地返回真或假。

同理，判断数值小于某值时也可以写 `(coins ?? 0) < 50`，把还没领过金币的玩家当作 `0` 枚处理。
:::

::: details 进阶说明：条件表达式的执行环境
条件表达式由内置的 GraalJS 引擎求值，支持 `Math`、`String`、`Array`、`Object` 等常用内置对象，且所有变量只读。动作行开头的 `(expr)` 必须返回布尔值（`true`/`false`），否则会挂起当前玩家对话并记录日志。完整沙箱与 6 个内置 Frame 变量见[条件表达式与选择器](/reference/conditions)。
:::

### 用 `check` 拦截命令序列

如果想在一条命令序列中途判断条件，把 `check <条件>` 写在前面——只要条件为假，同一序列里它后面的命令会全部跳过：

```dialog
[check !got_starter_kit; set got_starter_kit true; give @s minecraft:iron_sword 1]
```

与动作行条件 `(expr)` 不同，`check` 接受任意真值表达式（不必严格是布尔值），且即使表达式出错也只会终止当前命令序列，不会挂起整段对话。

## 实战技巧：用单键阶段号管理多步骤任务

制作多阶段任务时，推荐为每个任务分配一个清晰的状态键，用数字标识进度。例如灯塔任务 `quest_lighthouse`：

| `quest_lighthouse` | 阶段含义 | 与守塔人对话时的走向 |
| --- | --- | --- |
| 未设置（`== null`） | 尚未接取 | 介绍背景并弹出接取选项 |
| `1` | 寻找火种中 | 提醒去东边礁石祭坛 |
| `2` | 已取得火种 | 播放复命演出、发放奖励并推进到 `3` |
| `3` | 已完成 | 日常寒暄 |

NPC 的入口对话只需按阶段分流：

```dialog
(quest_lighthouse == null) [goto offer]
(quest_lighthouse == 1) [goto remind]
(quest_lighthouse == 2) [goto complete]
(quest_lighthouse == 3) [goto after]
```

无论玩家中途离开多久、做了哪些其他支线，或者你修改剧本并 `/reload`，只要重新和 NPC 对话，剧情都能准确从当前阶段衔接。

## 状态命名建议

1. **只用字母、数字和下划线，且以字母开头**（如 `quest_lighthouse`、`coins`、`visited_harbor`）。避免点号 `.` 与减号 `-`，这样既能在 `(条件)` 里直接当变量名写，也能让 VS Code 扩展准确推断类型并提供自动补全。
2. **不要使用系统保留名**（如 `global`、`frame` 等）。

::: details 系统保留名清单
请勿将普通状态命名为以下名称：
- 内部存档保留键：`dialogStack`、`dialogScriptChecksum`、`dialogSuspended`
- 命令关键字：`global`、`frame`
- 6 个内置对话变量：`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick`
:::

下一章我们看看如何把对话和状态接入 Minecraft 的世界事件：触发实体、原版选择器与 `.mjs` 脚本函数。
