# NPC、行为与技能

- **重载监听器**：`storyteller:npc_specs`（同时加载 NPC、技能与动画；安装顺序晚于 `storyteller:settings_load` 与 `storyteller:item_specs`）。
- **原子替换**：服务器运行中重载时，先暂存解析结果，待 `EndDataPackReload` 报告成功后再替换快照；重载失败时继续沿用旧快照。
- **生成命令**：`/summon storyteller:character ~ ~ ~ {npc: "<命名空间>:<路径>"}`

---

## NPC 定义：`data/<命名空间>/npc/**/*.json`

ID 为 `<命名空间>:<相对 npc/ 去掉 .json 的路径>`。严格校验 JSON，**不允许任何未知字段**。

| 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `name` | `string` | 无 | 支持 `&`/`§` 格式代码。去样式后的纯文本用于匹配对白说话人（多定义重名时按 ID 字典序首个生效）；带样式名称显示在头顶并替换聊天栏说话人。空字符串、无效或悬空格式代码会导致加载失败。 |
| `extends` | `string` | 无 | 父 NPC 定义 ID。缺失父定义或出现继承环会导致加载失败。继承规则见下。 |
| `visible` | `boolean` | `true` | 为 `false` 时客户端不渲染模型与名牌，但仍可被交互或攻击。 |
| `model` | `object` | 默认玩家皮肤 | 恰含 `id` 或 `gecko` 之一：<br>• `{"id": "<实体类型ID>"}`：复用原版实体渲染器（省略、`minecraft:player`、`minecraft:mannequin` 均使用 `ClientMannequin` 默认皮肤）。<br>• `{"gecko": {"geometry", "texture", "animations"}}`：三字段必填且禁多余字段。 |
| `voice` | `string` | `minecraft:entity.villager.ambient` | 已注册声音事件 ID。 |
| `damageable` | `boolean` | `false` | 为 `false` 时免疫原版伤害与火焰；为 `true` 时接受原版伤害。 |
| `events` | `object` | 无 | 可选 `attack`、`interact` 命令字符串（OP 权限、`@s`、非旁观、距离 `< entity_interaction_range + 3`；右键取消原版交互；攻击是否造成伤害由 `damageable` 决定）。 |
| `attributes` | `object` | 无 | `属性ID -> 有限数` 映射；属性必须已注册、为角色默认拥有且数值在允许范围内。 |
| `inventory` | `array` | 无 | 物品栏原型，槽位 `0..26`（不可重复）。每项恰含 `stack`（原版 `{id, count?, components?}`，禁空气、严格校验、顶层禁再写 `count`）或 `customItem`（已注册自定义物品 ID + 可选顶层 `count > 0`）。仅在实体首次绑定模板时填入，后续持久保存实际内容（重载不重置）。 |
| `goals` | `array` | 无 | AI 行为列表。有 Goal 时启用 AI、重力与方块碰撞；无 Goal 时关闭 AI 与重力保持静止。 |

### `extends` 继承规则

- **逐字段覆盖**：`name`、`visible`、`model`、`voice`、`events.attack`、`events.interact`、`damageable`。
- **按键合并**：`attributes`（子定义同名键覆盖父定义）。
- **整体替换**：`goals` 与 `inventory`（写 `[]` 可显式清空从父定义继承的列表）。

### 角色实体物理特性

`storyteller:character` 继承 `PathfinderMob`，实现 `InventoryCarrier` 与 `GeoEntity`：

- 永不自然清除、不可被实体推动、不受流体/活塞影响、不触发压力板。
- 每个服务器游戏刻比对模板实例，定义在重载中变化时自动停止旧行为并按新模板重新安装。

---

## 内置原版 Goal

`goals` 数组每项包含公共字段：`type`（必填）、`priority`（`>= 0` 整数，越小越优先，同级按数组顺序）、`selector`（`"goal"` 默认 | `"target"`）、`args`（必填）。

| `type` | `args` 参数 |
| --- | --- |
| `minecraft:panic` | `speedModifier`（有限正数），可选 `damageTypeTag`（默认 `minecraft:panic_causes`）；需 `damageable: true` |
| `minecraft:melee_attack` | `speedModifier`（有限正数），可选 `followEvenIfNotSeen`（默认 `false`） |
| `minecraft:hurt_by_target` | `{}`；需 `damageable: true` |
| `minecraft:nearest_attackable_target` | `targetType`（已注册实体类型，`minecraft:player` 匹配玩家），可选 `randomInterval`（默认 `10`，`>= 0`）、`mustSee`（默认 `true`）、`mustReach`（默认 `false`） |
| `minecraft:random_stroll` | `speedModifier`（有限正数），可选 `interval`（默认 `120`，`> 0`） |
| `minecraft:look_at_player` | `distance`（有限正数），可选 `probability`（默认 `0.02`，`0..1`）、`onlyHorizontal`（默认 `false`） |
| `minecraft:float` | `{}` |
| `minecraft:random_look_around` | `{}` |

---

## 动画与技能

### 动画文件：`data/<命名空间>/animation/**/*.json`

- 几何模型放资源包 `assets/<ns>/geckolib/models/...`，贴图放 `assets/<ns>/textures/...`；`stc build` 会自动把数据包里的动画同步到资源包 `assets/<ns>/geckolib/animations/...`。
- **动画 ID**：去掉 `animation/` 前缀、`.json` 后缀以及末尾的 `.animations` 或 `.animation`（例：`data/theatre/animation/npc/clerk.animation.json` → `theatre:npc/clerk`）。
- 文件必须包含顶层 `animations` 对象；即使未被任何 NPC 引用，所有动画文件也会在加载期校验。
- **时间轴事件**：在动画片段的 `"timeline"` 中写 `"0.4": "storyteller:emit <事件名>"`（同一时间点多条事件可写字符串数组）。

### 技能定义

JSON 技能与脚本注册技能共用同一 ID 空间，不可重复：

1. **纯动画 JSON**：`data/<命名空间>/skill/**/*.json`（ID 为 `<ns>:<相对路径>`），仅允许以下字段：
   - `clip`（必填）：动画片段名，需在对应动画文件中存在且 `animation_length > 0`。
   - `playback`（可选）：`"once"`（默认）或 `"loop"`。
   - `when`（可选）：JS 条件表达式。
2. **脚本注册**：在 `settings.json` 的 `load` 脚本中调用 `config.registerSkill(id, { clip, playback?, events?, when? })`：
   - `events` 为 `{ 事件名(entity, animationTick) { ... } }`，绑定时必须与动画片段中的 `storyteller:emit` 指令一一对应。

### 时间轴触发规则

- 动画时间单位为秒。若动作始于服务器刻 `S`，时间点 `t` 秒的事件在 `S + ceil(t * 20)` 刻执行（例：`0.425s` → `S + 9`，传入 `animationTick = 8.5`）。
- `t = 0` 的事件在 `play()` / `replace()` 返回前同步执行；时间点必须在 `[0, animation_length]` 内。
- 循环播放（`loop`）时，上一轮终点事件先于下一轮起点事件执行。
- 动作被中断时取消所有未执行的后续事件；控制器更新间隔 `> 1` 刻会中断当前播放。
- 时间轴事件**仅在服务端执行**，客户端按起始刻同步渲染动画。

---

## `storyteller:use_skill` 与 `when` 环境

`storyteller:use_skill` 要求角色必须配置 `model.gecko`。每游戏刻更新一次，每刻最多执行 1 次状态转换。

### `args` 结构

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `entry` | 是 | 初始状态名 |
| `states` | 是 | 状态表，每项含 `play`（技能别名）及可选 `transitions: [{ to, when? }]` |
| `controller` | 是 | `{ name, skills: { <别名>: { id, cooldownTicks?, when? } } }` |
| `when` | 否 | 启动整个状态机 Goal 的前置条件 |
| `flags` | 否 | 互斥标志数组：`MOVE`、`LOOK`、`JUMP`、`TARGET` |

### `when` 表达式环境

`when` 使用与对话条件**完全独立**的求值环境，参数为 `(entity, query, controller, playback)`：

- `query.targetWithin(distance)`：`distance` 须为有限非负数；目标存活且距离 `<= distance` 时返回 `true`。
- **`args.when`**：在 Goal 启动检查且入口技能可播放时求值，`playback` 为 `null`。
- **技能 / 别名 `when`**：冷却到期后先查技能级 `when` 再查别名级 `when`；空闲时 `playback` 为 `null`，`replace` 时为当前播放记录。
- **`transitions[].when`**：在到期关键帧事件执行后按声明顺序求值；`playback` 为当前播放记录（自然结束当刻仍可查 `playback.isFinished()`）。

---

## 脚本 Goal API

在 `settings.json` 的 `load` 脚本中通过 `config.registerGoal(id, factory)` 注册自定义行为（同名时内置 Goal 优先；脚本 ID 重复报错；每个角色的每个 Goal 条目拥有独立实例）：

```js
config.registerGoal('myrpg:patrol', (entity, args, context) => {
  const ctrl = context.createSkillController({ name: 'main', skills: { ... } })
  return {
    canUse() { return true },
    start() {},
    canContinueToUse() { return true },
    tick() {},
    stop() {},
    flags: ['MOVE'],
    interruptible: true,
    requiresUpdateEveryTick: true
  }
})
```

### 工厂参数

- `entity`：服务端 `Character` 实例。
- `args`：Gson `JsonObject` 副本。
- `context`（[GoalCreationContext](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/npc/goal/ScriptGoalFactory.kt)）：提供 `context.query` 与 `context.createSkillController(def)`。

### 返回对象成员

| 成员 | 必填 | 默认值 / 说明 |
| --- | --- | --- |
| `canUse()` | **是** | 返回 `boolean` |
| `start()` | 否 | Goal 启动时调用 |
| `canContinueToUse()` | 否 | 缺省时复调 `canUse()` |
| `tick()` | 否 | 控制器先推进并执行到期时间轴回调，随后调用脚本 `tick()` |
| `stop()` | 否 | 调用脚本 `stop()`，随后框架自动停止全部控制器 |
| `flags` | 否 | 互斥标志数组（`MOVE`/`LOOK`/`JUMP`/`TARGET`） |
| `interruptible` | 否 | 默认 `true` |
| `requiresUpdateEveryTick` | 否 | 默认 `false`（调用 `createSkillController` 后自动启用） |

### `SkillController` 与 `SkillPlayback`

- `SkillController`：`name` 在同一行为内非空唯一；冷却按控制器实例与别名分别计时，中断播放不停止冷却。
  - `canPlay(alias)`：检查冷却与 `when` 是否满足。
  - `play(alias)`：空闲时播放并返回 `SkillPlayback | null`。
  - `replace(alias)`：忙碌时也可检查并替换播放；若新技能条件不满足则保留旧动作并返回 `null`。
  - `stop()`：立即停止当前播放并取消剩余事件。
- `SkillPlayback`：提供 `isPlaying()`、`isFinished()`、`wasInterrupted()`。
- **重载替换**：数据包重载成功后停止旧行为并重新调用工厂创建新实例（播放状态与冷却重置，物品栏保留）。
