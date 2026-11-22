# 触发器、选择器与脚本函数

这一章介绍如何把 Storyteller 接入地图里的世界事件：用三种隐形触发实体响应玩家的移动、交互与方块操作，在原版实体选择器里读取状态，以及用 `.mjs` 脚本函数编写可复用的逻辑。

## 三种触发实体

三种触发实体均通过 `/summon` 配合 NBT 放置。触发时以触发玩家为 `@s`、管理员权限执行命令序列，并同样支持 `goto`/`set`/`check` 等短名。

::: info 通用特性
三种触发实体均无重力、免疫伤害/火焰/流体/活塞且永不自然刷没，旁观者不会触发；需要移除时直接 `/kill`。
:::

### 1. 区域触发器：`storyteller:collision_trigger`

检测玩家进入（`enter`）或离开（`leave`）由 `x1,y1,z1` 与 `x2,y2,z2`（相对实体坐标的两个角点偏移）围成的区域。

放置一个 5×3×5 的单次开场触发区：

```mcfunction
/summon storyteller:collision_trigger ~ ~ ~ {
  x1: -2.5, y1: 0.0, z1: -2.5,
  x2:  2.5, y2: 3.0, z2:  2.5,
  enter: "check !visited_courtyard; set visited_courtyard true; goto courtyard:intro"
}
```

对于只想触发一次的区域入口，记住固定组合：**`check !记号; set 记号 true; goto ...`**。

::: details 为什么一定要加 `check !visited_courtyard`？
`collision_trigger` 记录「当前谁在区域内」的集合只保存在内存中，不写入存档。如果玩家站在区域内重连、区块重新加载或服务器重启，`enter` 会再次触发。配合状态标记与 `check` 可以彻底避免重复触发。
:::

### 2. 交互触发器：`storyteller:interact_trigger`

固定 1×1 的隐形碰撞盒，玩家右键（`runInteract`）或左键攻击（`runAttack`）时触发并阻止原版交互。适合套在石碑、告示牌或装饰盔甲架上：

```mcfunction
/summon storyteller:interact_trigger ~ ~ ~ {
  runInteract: "goto clues:ancient_tablet"
}
```

### 3. 方块触发器：`storyteller:block_trigger`

监听实体所在那一格方块的破坏（`runBreak`）与放置（`runPlace`）：

```mcfunction
/summon storyteller:block_trigger ~ ~ ~ {
  runBreak: "check quest_lighthouse == 1; set quest_lighthouse 2; goto reef:found_ember"
}
```

还可以设置 `cancel` 字段，按策略阻止玩家破坏或放置该格方块：

- `never`（默认）：不阻止，在破坏或放置完成后触发命令；
- `always`：始终阻止破坏或放置（若配置了命令，会先执行命令再阻止）；
- `onFailure`：当对应命令调用未成功（例如被 `check` 拦截、扣除物品失败或原版命令未通过）时阻止；
- `onSuccess`：当对应命令调用成功时阻止。

例如要求玩家推进到指定任务阶段才能挖掉机关方块，未达条件时自动还原方块：

```mcfunction
/summon storyteller:block_trigger ~ ~ ~ {
  runBreak: "check quest_lighthouse == 1; set quest_lighthouse 2; goto reef:found_ember",
  cancel: "onFailure"
}
```

如果命令序列中某条原版命令允许失败而不应中断后续命令或触发 `onFailure` 取消，可以用 `try` 包裹该条命令（如 `try clear @s minecraft:apple 1; say done`）。

::: tip 查看已放置的触发器
执行 `/st debug` 后，触发器会显示彩色线框（区域为**红**、交互为**绿**、方块为**蓝**）。手持原版调试棒点击触发器，可在聊天栏直接打印其全部 NBT 属性且不触发命令。
:::

## 原版实体选择器字段

Storyteller 向原版实体选择器添加了三个参数（仅匹配玩家），可以直接用在命令方块、数据包函数或进度中：

| 参数 | 作用 | 示例 |
| --- | --- | --- |
| `st_key=<键>` | 存在该状态键 | `@a[st_key=quest_lighthouse]` |
| `st_value=<值>` | 该键的值等于指定值（**必须写在 `st_key` 之后**） | `@a[st_key=quest_lighthouse,st_value=3]` |
| `st_predicate=<条件>` | 满足条件表达式 | `@a[st_predicate="coins >= 50 && !vip"]` |

示例：给所有完成灯塔任务的玩家播放火焰粒子：

```mcfunction
/execute as @a[st_key=quest_lighthouse,st_value=3] at @s run particle minecraft:flame ~ ~2 ~ 0.3 0.3 0.3 0.01 5
```

## 使用 JavaScript 脚本函数（`.mjs`）

在地图开发里，经常会遇到一串需要重复用到的状态操作或条件结算——比如发奖励、更新好感度、顺带给全服计数器加一，或者根据多个条件算一个返回值给计分板。与其在好几个对话文件里反复抄同一长串命令，直接写一个 `.mjs` 脚本函数会清爽得多。

在 `data/<命名空间>/scripts/` 下新建任意 `.mjs` 文件并导出函数，例如 `data/myrpg/scripts/rewards.mjs`：

```js
export function settleQuest({ player, global, param }) {
  const bonus = param.fast ? 50 : 20
  player.coins = (player.coins ?? 0) + bonus
  global.total_cleared = (global.total_cleared ?? 0) + 1
  return bonus
}
```

函数 ID 为 `<命名空间>:<导出函数名>`（与文件名和子目录无关）。在对话脚本、触发器或原版命令里，用 `/st run` 就能直接调用，还能通过 NBT 复合标签传递参数：

```dialog
[st run myrpg:settleQuest {fast: 1b}]
向导: 干得漂亮！你现在一共有 $get coins$ 枚金币。
```

如果函数返回整数，还可以直接配合原版 `execute store result` 写进计分板：

```mcfunction
/execute store result score @s reward run st run myrpg:settleQuest {fast: 1b}
```

::: details 进阶说明：脚本函数的参数对象与限制
- 参数对象包含 `player`（读写当前玩家自有状态）、`global`（读写全局状态）、`view`（只读合并视图）、`param`（传入的 NBT 复合标签视图）与 `ctx`（`source`、`player`、`server`、`scriptId`、`frame`）。
- 赋 `null`/`undefined` 或 `delete` 可删除状态键；支持嵌套数组与普通对象原地修改并自动写回存档。
- `.mjs` 模块内所有导出必须是函数，不支持 `import` 与 `export default`；函数在服务端主线程同步执行，无执行超时限制，切勿编写死循环。完整规格见[脚本函数参考](/reference/script-functions)。
:::

下一章我们开始制作地图里真正活起来的角色——NPC 与基础行为。
