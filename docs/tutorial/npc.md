# NPC 与基础行为

Storyteller 提供了专用的角色实体 `storyteller:character`，只需在数据包里写一份 JSON 定义，就能定制它的外观、名字样式、说话语音、交互事件、基础属性、物品栏以及 AI 行为（Goal），甚至用 JavaScript 编写自定义行为。

## 定义一个基础 NPC

在 `data/<命名空间>/npc/` 下新建 JSON 文件，ID 为 `<命名空间>:<相对 npc/ 去掉 .json 的路径>`。例如创建 `data/myrpg/npc/keeper.json`（ID 为 `myrpg:keeper`）：

```json
{
  "name": "&6守塔人老陈",
  "model": { "id": "minecraft:villager" },
  "voice": "minecraft:entity.villager.ambient",
  "damageable": false,
  "events": {
    "interact": "goto keeper:keeper"
  }
}
```

`/reload` 后用 `/summon` 将他放置到地图里：

```mcfunction
/summon storyteller:character ~ ~ ~ {npc: "myrpg:keeper"}
```

这个配置在游戏里的实际效果是：
- 场上出现一位头顶金色「守塔人老陈」名牌的村民外观角色；
- 因为没有写 `goals`，他会关闭 AI 与重力，安稳站在原地，无敌且不会被玩家或水流推走；
- 玩家右键他会直接启动 `keeper:keeper` 对话；
- 更棒的是，只要任意对话脚本里播到 `守塔人老陈: ...`（按去掉颜色代码后的纯文本匹配），32 格内最近的同名 NPC 会自动转向玩家、挥手并播放 `voice`，聊天栏里的说话人名字也会自动替换为带样式的 `&6守塔人老陈`。

### NPC 定义可用字段速览

NPC JSON 严格校验字段名，以下是全部可用字段（完整边界与类型校验见[NPC、行为与技能参考](/reference/npc)）：

| 字段 | 作用 | 默认值 / 说明 |
| --- | --- | --- |
| `name` | 角色名称 | 支持 `&`/`§` 格式代码；用于头顶名牌与对白说话人匹配 |
| `extends` | 继承父模板 ID | 复用已有 NPC 配置，见下文 |
| `visible` | 是否可见 | 默认 `true`；设为 `false` 隐藏模型与名牌但仍可交互 |
| `model` | 角色外观 | `{"id": "<原版实体ID>"}` 或 `{"gecko": {...}}`（省略时默认玩家外观） |
| `voice` | 说话语音 | 默认 `minecraft:entity.villager.ambient` |
| `damageable` | 是否可受伤 | 默认 `false`（免疫一切伤害与火焰） |
| `events` | 交互/受击命令 | 可配置 `interact`（右键）与 `attack`（左键） |
| `attributes` | 基础属性 | 如 `minecraft:max_health`、`minecraft:movement_speed` 等 |
| `inventory` | 初始物品栏 | 槽位 `0..26`，支持原版 `stack` 或自定义物品 `customItem` |
| `goals` | AI 行为列表 | 为空时静止；非空时启用 AI、重力与地形碰撞 |

## 用 `extends` 复用模板

如果地图里有十几个外观、血量和装备都差不多的卫兵，不必把同一份配置复制十遍。先建一个基础模板 `data/myrpg/npc/base_guard.json`：

```json
{
  "model": { "id": "minecraft:player" },
  "damageable": true,
  "attributes": {
    "minecraft:max_health": 40.0,
    "minecraft:attack_damage": 6.0
  },
  "inventory": [
    { "slot": 0, "stack": { "id": "minecraft:iron_sword", "count": 1 } }
  ]
}
```

然后具体的城门卫兵 `data/myrpg/npc/gate_guard.json` 只需要继承它，并改掉名字、交互对话和个别属性：

```json
{
  "extends": "myrpg:base_guard",
  "name": "&b东门卫兵",
  "attributes": {
    "minecraft:movement_speed": 0.3
  },
  "events": {
    "interact": "goto guards:east_gate"
  }
}
```

- 普通字段（`name`、`model`、`events` 等）由子定义覆盖父定义；
- `attributes` 会**按键合并**（东门卫兵会同时拥有 40 点血量、6 点攻击和 0.3 移速）；
- `goals` 与 `inventory` 会**整体替换**（写 `[]` 可以清空继承来的列表）。

## 让 NPC 动起来：配置内置 Goal

只要在配置里加上非空的 `goals`，角色就会自动开启 AI、重力和方块碰撞。来看一个**会在港口溜达、看到玩家会抬头打量、被打后还会拔剑反击**的卫兵配置：

```json
{
  "extends": "myrpg:base_guard",
  "name": "&b港口卫兵",
  "goals": [
    { "type": "minecraft:float", "priority": 0, "args": {} },
    { "type": "minecraft:melee_attack", "priority": 1, "args": { "speedModifier": 1.1 } },
    { "type": "minecraft:look_at_player", "priority": 2, "args": { "distance": 8.0 } },
    { "type": "minecraft:random_stroll", "priority": 3, "args": { "speedModifier": 0.6 } },
    { "type": "minecraft:hurt_by_target", "priority": 1, "selector": "target", "args": {} }
  ]
}
```

这段配置里每一项的意图和最终效果非常明确：

- **`selector` 分工**：Goal 分成两条独立的轨道——默认的 `"goal"` 负责**做什么动作**（游泳、追打、看人、散步），`"target"` 负责**把谁当成敌对目标**。
- **`priority` 优先级**：数字越小越优先。平时没有敌人时，卫兵会在优先级 2 和 3 之间活动——8 格内有玩家就抬头看玩家（`look_at_player`），没事就在周围以 0.6 倍速慢慢踱步（`random_stroll`）；一旦掉进水里，优先级 0 的 `float` 会立刻保证他先浮起来。
- **反击闭环**：`hurt_by_target`（放在 `"target"` 轨道上）让卫兵在受到攻击时把攻击者锁定为目标（注意需要 `damageable: true`）；一旦锁定了目标，优先级 1 的 `melee_attack` 就会压过看人和散步，立刻以 1.1 倍速追上去近战反击。

### 全部内置原版 Goal

除了上面用到的，Storyteller 还内置了以下原版 Goal（详细参数范围见[内置原版 Goal 参考](/reference/npc#内置原版-goal)）：

- 行动类（`selector: "goal"`）：`minecraft:float`（落水浮起）、`minecraft:panic`（受击逃跑，需 `damageable: true`）、`minecraft:melee_attack`（近战追击）、`minecraft:random_stroll`（随机漫步）、`minecraft:look_at_player`（注视玩家）、`minecraft:random_look_around`（四处张望）。
- 索敌类（`selector: "target"`）：`minecraft:hurt_by_target`（反击攻击者，需 `damageable: true`）、`minecraft:nearest_attackable_target`（主动锁定最近的指定实体类型，例如 `minecraft:zombie` 或 `minecraft:player`）。

::: tip 想编写自定义 NPC 行为？
当内置原版 Goal 满足不了你的需求（例如定点巡逻、自定义冷却动作或组合技能连招）时，可以用 JavaScript 编写自定义 Goal。这部分涉及 Minecraft 的 Goal 调度机制与脚本编程，请参阅进阶教程中的[MC Goal 系统与自定义 Goal](/advanced/custom-goals)。
:::

下一章我们来看**自定义物品与配方改写**，之后再回到 NPC 的进阶演出——**GeckoLib 动画与技能**。
