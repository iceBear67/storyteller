# NPC 行为与技能

## 定义角色

Minecraft 26.3 的客户端和服务端都需要安装 GeckoLib 5.5.7。

将下列内容保存为 `data/theatre/npc/clerk.json`。使用 `/summon storyteller:character ~ ~ ~ {npc:"theatre:clerk"}` 生成角色。

```json
{
  "name": "售票员",
  "model": {
    "gecko": {
      "geometry": "theatre:npc/clerk",
      "texture": "theatre:textures/entity/clerk.png",
      "animations": "theatre:npc/clerk"
    }
  },
  "inventory": [
    {"slot": 0, "stack": {"id": "minecraft:paper", "count": 16}}
  ],
  "goals": [
    {
      "type": "storyteller:use_skill",
      "priority": 2,
      "args": {
        "flags": ["LOOK"],
        "when": "!entity.getInventory().getItem(0).isEmpty()",
        "controller": {
          "name": "hands",
          "skills": {"stamp": {"id": "theatre:stamp", "cooldownTicks": 60}}
        },
        "entry": "stamping",
        "states": {"stamping": {"play": "stamp"}}
      }
    }
  ]
}
```

`inventory` 使用编号 0 至 26 的槽位。原版物品接受物品定义中的 `components`，自定义物品使用 `{"slot":1,"customItem":"theatre:ticket","count":4}`。实体首次取得模板时填入物品，之后保存实际内容，包括已经取空的物品栏。

存在 Goal 的角色启用 AI、重力和方块碰撞。设置 `damageable: true` 可以让角色受到原版伤害，玩家攻击时也会运行已配置的 `events.attack`。使用 `attributes` 指定基础属性，例如 `{"minecraft:movement_speed":0.28,"minecraft:attack_damage":5,"minecraft:max_health":30}`。

`extends` 按属性标识符合并 `attributes`。子定义提供的 `goals` 和 `inventory` 分别替换从父定义继承的整个数组，空数组可以清除继承值。模型整体继承，使用原版外观时写作 `"model":{"id":"minecraft:villager"}`。

## 原版 Goal

Goal 的 `priority` 为非负整数，数值较小的条目优先。同优先级按数组顺序注册。`selector` 缺省为 `goal`。负责选择攻击目标的条目应指定 `"selector":"target"`。

| 类型 | 构造参数 |
|---|---|
| `minecraft:panic` | `speedModifier`，可选 `damageTypeTag`，缺省使用 `minecraft:panic_causes`。需要可受伤的实体。 |
| `minecraft:melee_attack` | `speedModifier`，可选布尔值 `followEvenIfNotSeen`。配合目标选择器和基础攻击伤害使用。 |
| `minecraft:hurt_by_target` | 空对象。受到生物伤害后选择反击目标。 |
| `minecraft:nearest_attackable_target` | `targetType` 为实体类型标识符，可选 `randomInterval`、`mustSee`、`mustReach`。 |
| `minecraft:random_stroll` | `speedModifier`，可选 `interval`。 |
| `minecraft:look_at_player` | `distance`，可选 `probability`、`onlyHorizontal`。 |
| `minecraft:float`、`minecraft:random_look_around` | 空对象。 |

例如，以下守卫会在附近寻找僵尸，使用原版寻路接近当前目标，并按照基础攻击伤害进行近战攻击。`targetType` 指定要寻找的生物，`speedModifier` 是寻路速度倍率。

```json
{
  "damageable": true,
  "attributes": {"minecraft:movement_speed": 0.28, "minecraft:attack_damage": 5},
  "goals": [
    {"type": "minecraft:nearest_attackable_target", "selector": "target", "priority": 1,
     "args": {"targetType": "minecraft:zombie"}},
    {"type": "minecraft:melee_attack", "priority": 2, "args": {"speedModifier": 1.1}}
  ]
}
```

## 动画与关键帧

角色的几何模型放在 `assets/theatre/geckolib/models/npc/clerk.geo.json`，贴图放在 `assets/theatre/textures/entity/clerk.png`。动画文件放在 `data/theatre/animation/npc/clerk.animation.json`。执行 `stc build` 时，工具会将动画同时写入客户端资源包的 `geckolib/animations/` 目录。

```json
{
  "format_version": "1.8.0",
  "animations": {
    "animation.clerk.stamp": {
      "animation_length": 0.8,
      "bones": {"right_arm": {"rotation": {"0": [0,0,0], "0.4": [-45,0,0], "0.8": [0,0,0]}}},
      "timeline": {"0.4": "storyteller:emit consume"}
    }
  }
}
```

## 注册技能与事件回调

在 `data/storyteller/settings.json` 的 `load` 数组中加入 `theatre:configure`。新建文件时可以使用以下内容。已有文件应保留原来的设置和加载函数。

```json
{"defaultAudienceSelector": "@s", "load": ["theatre:configure"]}
```

将以下函数放入 `data/theatre/scripts/clerk.mjs`。`theatre:configure` 取自数据包命名空间和函数导出名。服务端每次加载数据包都会按 `load` 中的顺序调用注册函数，传入本次加载使用的 `config`。模块命名与导出规则见[脚本函数](./script-functions)。

```javascript
export function configure(config) {
  config.registerSkill("theatre:stamp", {
    clip: "animation.clerk.stamp",
    playback: "once",
    events: {
      consume(entity, animationTick) {
        entity.getInventory().removeItem(0, 1)
      }
    }
  })
}
```

`config.registerSkill(id, definition)` 注册可供多个行为或角色引用的技能。上例中，`theatre:stamp` 是技能标识符，`animation.clerk.stamp` 是模型动画文件中的片段名，`consume` 是该片段时间轴上的事件名。NPC 通过控制器里的动作别名 `stamp` 播放这个技能。

| `definition` 字段 | 取值与用途 |
| --- | --- |
| `clip` | 必填字符串。必须在角色的 `model.gecko.animations` 指向的文件中找到同名片段，且片段的 `animation_length` 大于零。 |
| `playback` | 缺省为 `"once"`，片段结束时完成。使用 `"loop"` 会重复播放，直到动作被停止或替换。 |
| `events` | 可选对象。键为 `storyteller:emit` 后面的事件名，值为 `(entity, animationTick) => { ... }` 函数。绑定时，每个事件名都应出现在片段中，每条 `emit` 指令都应有对应函数。同一事件名可以出现多次。 |
| `when` | 可选的 JavaScript 表达式字符串，例如 `"entity.isAlive()"`。每次尝试使用技能时求值，应返回布尔值。 |

时间轴以秒为单位。设动作开始于服务端游戏刻 `S`，则 `0.425` 秒的指令在 `S + 9` 执行，回调收到的 `animationTick` 为 `8.5`（`0.425 × 20`）。时间为零的回调在 `play()` 或 `replace()` 返回前执行。回调收到正在播放该动作的服务端 `Character`，可以读取目标、消耗物品或改变实体状态，回调的返回值会被忽略。例中的售票员在第 8 个游戏刻消耗一张纸。

同一时间的多条指令可以写成字符串数组，按数组顺序执行。事件时间须在零到 `animation_length` 之间，包含两个端点。循环播放时，上一轮终点的事件先于下一轮起点的事件，回调参数始终为片段内的游戏刻数。动作中断后，余下事件取消。若控制器两次更新相隔超过一个游戏刻，当前播放也会中断。客户端根据同步的起始游戏刻显示动画，中途看到角色的玩家会看到当前进度，事件回调只在服务端执行。

只有动画的技能可以直接写入 `data/theatre/skill/wave.json`，例如 `{"clip":"animation.clerk.wave","playback":"once"}`。技能文件接受 `clip`、`playback` 和 `when`。需要处理 `emit` 的技能使用脚本注册。两种注册方式共用技能标识符，同一个标识符只能定义一次。

## 使用状态转换

`storyteller:use_skill` 的 `when` 决定能否进入 `entry` 状态。每个状态用 `play` 指定控制器中的动作别名。`transitions` 按顺序选择首个条件成立且动作可播放的目标状态。一个游戏刻最多转换一次。自然结束后没有可用转换时，Goal 结束。

```json
{
  "play": "raise",
  "transitions": [
    {"to":"bash","when":"playback.isFinished() && query.targetWithin(2.5)"},
    {"to":"lower","when":"playback.isFinished()"}
  ]
}
```

### 条件表达式可读取哪些值

`when` 使用 JavaScript 表达式字符串，直接写 `"query.targetWithin(2.5)"` 即可。可用参数为当前角色 `entity`、查询对象 `query`、当前控制器 `controller` 和播放记录 `playback`。表达式独立编译。工厂里的局部变量和 `args` 可在工厂返回的回调中通过闭包访问。

| `when` 的位置 | 检查时机 | `playback` 的值 |
| --- | --- | --- |
| `use_skill` 的 `args.when` | 调度器检查能否启动行为，且入口动作可播放时 | `null` |
| 技能定义、`controller.skills.<别名>` | 别名冷却到期后，先检查技能条件，再检查别名条件，两者均须通过 | 空闲时为 `null`，尝试替换正在运行的动作时为当前播放记录 |
| `states.<状态>.transitions[].when` | 进入状态后的后续游戏刻，执行到期关键帧后按声明顺序检查 | 当前状态保存的播放记录，自然结束的当刻仍可查询 `isFinished()` |

条件可能在同一游戏刻多次求值。将读取目标和库存的判断写在条件中，将消耗物品等操作放进关键帧回调。定义状态转换时，`to` 引用同一行为的状态名，`play` 引用控制器里的动作别名。进入新状态后，控制器播放对应动作。

## JavaScript Goal

### 从 NPC 配置传入构造参数

可以让售票员根据剩余票纸数量决定何时盖章。保留前面的模型、物品栏、动画和 `theatre:stamp` 注册函数，将 `clerk.json` 的 `goals` 数组替换为以下内容。这里的 `minimumPapers` 是脚本自行定义的参数。

```json
[
  {
    "type": "theatre:stamp_paper",
    "priority": 2,
    "args": {
      "minimumPapers": 4,
      "controller": {
        "name": "hands",
        "skills": {"stamp": {"id": "theatre:stamp", "cooldownTicks": 60}}
      }
    }
  }
]
```

在同一个 `clerk.mjs` 中添加以下导出，并在 `settings.json` 的 `load` 数组中追加 `"theatre:configureClerkGoals"`。售票员的槽位 0 用来存放票纸。工厂读取最低数量，行为每次准备盖章时检查槽位中的实际数量，扣除票纸的时刻仍由动画中的 `consume` 事件决定。

```javascript
export function configureClerkGoals(config) {
  config.registerGoal("theatre:stamp_paper", (entity, args, context) => {
    const minimumPapers = args.get("minimumPapers").getAsInt()
    const hands = context.createSkillController(args.getAsJsonObject("controller"))
    let action = null

    return {
      flags: ["LOOK"],
      canUse() {
        return entity.getInventory().getItem(0).getCount() >= minimumPapers
          && hands.canPlay("stamp")
      },
      start() {
        action = hands.play("stamp")
      },
      canContinueToUse() {
        return action !== null && action.isPlaying()
      },
      stop() {
        action = null
      }
    }
  })
}
```

### 工厂与行为的生命周期

`config.registerGoal(id, factory)` 记录工厂函数。同一脚本行为标识符重复注册会报错。服务端为角色安装 `goals` 条目时调用 `factory(entity, args, context)`，每个角色的每个条目都有独立实例。工厂必须返回包含 `canUse()` 的对象。一次实例可以多次启动、停止。上例的 `action` 由该实例独占，重新加载定义并重新安装行为时会重新创建。

| 工厂参数 | 类型与用法 |
| --- | --- |
| `entity` | 当前服务端 `Character`，可以调用公开的实体方法。例如用 `entity.getInventory().getItem(0)` 读取槽位，用 `entity.getTarget()` 取得当前攻击目标。 |
| `args` | 该条目构造参数的 Gson `JsonObject` 副本，缺省为空对象。用 `args.has("range")` 检查可选字段，`args.get("range").getAsDouble()` 读取数字，`args.getAsJsonObject("controller")` 读取嵌套对象。修改副本只影响本次工厂调用取得的数据。 |
| `context` | 当前行为实例的 `GoalCreationContext`。`context.query` 提供实体查询，`context.createSkillController(definition)` 用于创建归该实例管理的控制器。 |

工厂返回的回调均无参数，可以直接访问闭包中的 `entity`、`args` 和 `context`。

| 成员 | 调用时机及缺省行为 |
| --- | --- |
| `canUse(): boolean` | 必填。调度器检查能否启动行为。此时可以调用 `canPlay()` 查询动作。 |
| `start()` | 启动时调用一次，进入回调时控制器已经启用，可以调用 `play()`。 |
| `canContinueToUse(): boolean` | 运行期间决定能否继续，缺省时原版会再次调用 `canUse()`。若启动条件包含 `canPlay()`，应像上例一样用播放记录判断能否继续，因为播放期间控制器处于占用状态。 |
| `tick()` | 每次行为更新时调用。该行为的所有控制器先推进时间轴并执行到期回调，然后才调用脚本的 `tick()`。 |
| `stop()` | 行为结束或被中断时调用。随后框架停止全部所属控制器并取消剩余事件。可以在这里清除脚本保存的临时状态。 |
| `flags` | 可选字符串数组，缺省为空。可以使用原版的 `MOVE`、`LOOK`、`JUMP`、`TARGET`，向同一选择器声明需要独占的控制项。 |
| `interruptible` | 布尔值，缺省为 `true`。决定优先级更高且控制项冲突的行为能否抢占当前行为。 |
| `requiresUpdateEveryTick` | 布尔值，缺省为 `false`，由原版安排更新。设为 `true` 可在运行期间逐个游戏刻更新。创建技能控制器后自动启用逐刻更新。 |

`context.query.targetWithin(distance)` 和条件表达式中的 `query.targetWithin(distance)` 调用同一个 Kotlin 查询。参数是以方块为单位的有限非负数。当前攻击目标存活且距离小于或等于该值时返回 `true`，没有目标时返回 `false`。例如，给守卫配置前面的目标选择器后，脚本可以用 `context.query.targetWithin(2.5)` 判断僵尸是否已经接近。

### 控制器与播放记录

在工厂返回前调用 `context.createSkillController(definition)`，传入 Gson `JsonObject` 或可序列化为 JSON 的普通 JavaScript 对象。角色需要配置 `model.gecko`。一个行为可以创建多个控制器，例如分别播放手部和头部动画。每个控制器的 `name` 在该行为内必须非空白且唯一。客户端按 NPC 的行为声明顺序和控制器创建顺序应用同时播放的动作。

`definition.skills` 以动作别名为键。每项都需要提供技能标识符 `id`，可以提供 `when` 和非负整数 `cooldownTicks`。冷却缺省为零，从成功开始播放的游戏刻起算，按控制器实例和别名分别记录。中断动作后，已经开始的冷却继续计时。下面的写法可以替换示例工厂中创建 `hands` 的语句，并为该别名添加角色必须存活的条件。

```javascript
const hands = context.createSkillController({
  name: "hands",
  skills: {
    stamp: {id: "theatre:stamp", cooldownTicks: 60, when: "entity.isAlive()"}
  }
})
```

| `SkillController` 方法 | 返回值与行为 |
| --- | --- |
| `canPlay(alias)` | 返回布尔值。控制器空闲、别名冷却到期且所有使用条件成立时返回 `true`。 |
| `play(alias)` | 启动空闲控制器，成功时返回本次的 `SkillPlayback`。控制器忙碌、仍在冷却或条件未通过时返回 `null`。 |
| `replace(alias)` | 即使忙碌也检查新动作的冷却与条件。成功时中断旧动作，返回新动作的播放记录。条件或冷却检查未通过时返回 `null`，旧动作继续。 |
| `stop()` | 中断当前动作，空闲时调用也可以。返回值无需使用。 |

方法参数使用控制器中声明的别名，如 `hands.play("stamp")`。尝试启动未声明的别名或在行为启动前播放技能会报错。`canPlay()` 可以用于启动检查，但不预留动作，实际开始播放时会重新检查条件。

每次成功播放都会产生独立的 `SkillPlayback`。`isPlaying()` 表示仍在运行，`isFinished()` 表示单次播放已自然结束，`wasInterrupted()` 表示播放被中断。保留旧记录可以在替换动作后查询旧动作的结果。上例把这份记录放在工厂的局部变量中，因此两个售票员同时使用同一技能时，各自查询自己的播放状态。

### 配置错误会在何时出现

- **加载数据包时**，服务端执行 `settings.json` 中的注册函数，并解析 NPC 配置。找不到注册函数、技能标识符重复或 NPC 引用未知行为类型时，加载会失败。`storyteller:use_skill` 在此时绑定模型片段和关键帧，因此缺少片段或事件名拼写不一致也会在这里报告。
- **角色安装脚本行为时**，服务端调用工厂并解析传给 `createSkillController()` 的配置。此时才会检查工厂返回的 `canUse` 是否为函数，以及脚本创建的控制器能否找到对应的技能、片段和事件。
- **角色重新加载定义时**，原有行为停止，服务端再次调用工厂，为角色创建新的行为实例和控制器。新实例从头记录播放进度和冷却时间。角色已经初始化的物品栏会保留实际内容。
