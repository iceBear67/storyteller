# MC Goal 系统与自定义 Goal

当内置的原版 Goal 和 `storyteller:use_skill` 不足以表达复杂的 NPC 逻辑（例如巡逻路线、多阶段 Boss 行为、组合技能连招或自定义交互条件）时，你可以直接用 JavaScript 编写自定义 Goal 接入 Minecraft 原版的 `GoalSelector` 调度体系。

本章面向具备基本编程常识的作者，先拆解 Minecraft 原版的 Goal 调度机制，再系统讲解 Storyteller 的脚本 Goal 接口与常见实战模式。

---

## Minecraft 的 Goal 调度模型

`storyteller:character` 继承自原版 `PathfinderMob`。当 NPC 配置了非空的 `goals` 时，角色启用 AI、重力与地形碰撞，并将每条 Goal 按 `selector` 字段安装到两个独立的 `GoalSelector` 实例中：

- **`goalSelector`（`selector: "goal"`，默认）**：负责具体行动（移动、攻击、注视、播放技能等）。
- **`targetSelector`（`selector: "target"`）**：负责索敌与更新 `entity.target`（例如 `minecraft:hurt_by_target`、`minecraft:nearest_attackable_target`）。

两个调度器**互相独立运行**，互不抢占标志位。

### 生命周期

每个 `Goal` 本质上是一个由 `GoalSelector` 驱动的状态机回调对象：

```text
  [未运行] ── canUse() == true 且无冲突 ──▶ start() ──▶ [运行中]
     ▲                                                    │
     │                                       每轮 tick:    │
     │                                  canContinueToUse() │
     │                                    ├─ true  ──▶ tick()
     └────────── stop() ◀─────────────────┴─ false 或被高优先级抢占
```

- **`canUse()`**：Goal 未运行时，调度器定期轮询以判断是否可以启动。
- **`start()`**：启动时调用一次，适合初始化计时器、目标点或开启技能。
- **`canContinueToUse()`**：Goal 运行中每轮检查；返回 `false` 时停止并调用 `stop()`。若未提供该函数，原版默认复调 `canUse()`。
- **`tick()`**：Goal 持续运行期间的更新逻辑。
- **`stop()`**：结束或被抢占时调用一次，负责清理导航、重置状态与释放资源。

### 优先级（`priority`）、互斥标志（`flags`）与可中断性（`interruptible`）

Minecraft 使用 **4 种互斥标志（`Goal.Flag`）** 协调同一 `GoalSelector` 内的多个 Goal：

| Flag | 含义 | 典型使用者 |
| --- | --- | --- |
| `MOVE` | 占据寻路与移动控制（`Navigation` / `MoveControl`） | 漫步、追击、巡逻 |
| `LOOK` | 占据头部朝向控制（`LookControl`） | 注视玩家、四处张望、瞄准 |
| `JUMP` | 占据跳跃控制（`JumpControl`） | 落水浮起 `FloatGoal` |
| `TARGET` | 占据索敌控制（通常用于 `targetSelector`） | `HurtByTargetGoal`、`NearestAttackableTargetGoal` |

调度规则如下：

1. **无 Flag 冲突可并发**：例如 `float`（`JUMP`）与 `look_at_player`（`LOOK`）没有交集，可以同时处于运行态。
2. **有 Flag 冲突看优先级与 `interruptible`**：
   - `priority` 为 `>= 0` 的整数，**数值越小优先级越高**（同优先级按 JSON 数组顺序）。
   - 若待启动 Goal 与某个运行中 Goal 共享任意 Flag，只有当**待启动 Goal 优先级严格更高**，**且**运行中 Goal 的 `interruptible` 为 `true`（默认值）时，调度器才会先调用旧 Goal 的 `stop()` 再启动新 Goal；否则新 Goal 被阻塞。
   - 因此，把某个关键动作（如 Boss 不可打断的蓄力大招）设为 `interruptible: false` 并占据 `['MOVE', 'LOOK']`，就能防止其他高优先级移动或注视 Goal 在半途把它打断。

### 更新频率：`requiresUpdateEveryTick`

原版 `GoalSelector` 为了节约服务端开销，默认对普通 Goal **每隔 2 tick 才调用一次 `tick()`**。如果你编写的 Goal 依赖逐刻计时、平滑转向或精确技能同步，需要显式设置：

```js
requiresUpdateEveryTick: true
```

在 Storyteller 中，只要你在工厂内通过 `context.createSkillController(...)` 创建了任意技能控制器，框架会自动把 `requiresUpdateEveryTick` 置为 `true`（控制器若跳帧更新会触发播放中断保护）。

---

## 编写并注册自定义 Goal

注册一个自定义 Goal 分为三步：

1. 在 `data/<命名空间>/scripts/*.mjs` 中导出配置函数，调用 `config.registerGoal(id, factory)`；
2. 在 `data/storyteller/settings.json` 的 `load` 数组中登记 `<命名空间>:<导出名>`；
3. 在 NPC JSON 的 `goals` 数组中通过 `type` 引用该 ID，并用 `args` 传入参数对象。

> 注意：如果注册的 ID 与内置 Goal（如 `minecraft:float`、`storyteller:use_skill`）重名，**内置 Goal 优先**；脚本之间注册重复 ID 会导致重载失败。

### 工厂函数签名与 `ParameterizedGoal` 包装行为

工厂函数在**每个角色安装每条 Goal 时独立调用一次**（也就是说，同一 NPC 模板生成 10 个角色实体，会创建 10 份独立的闭包状态）：

```js
config.registerGoal('myrpg:my_goal', (entity, args, context) => {
  // 1. 解析 args（Gson JsonObject 副本）
  // 2. 可选：在此处调用 context.createSkillController(...)
  // 3. 返回生命周期钩子对象
  return {
    canUse() { return true },
    start() {},
    canContinueToUse() { return true },
    tick() {},
    stop() {},
    flags: ['MOVE', 'LOOK'],
    interruptible: true,
    requiresUpdateEveryTick: true
  }
})
```

#### 三个核心参数

| 参数 | 类型 / 能力 | 注意事项 |
| --- | --- | --- |
| `entity` | 服务端 `Character`（`PathfinderMob` 子类） | 可直接访问 `level()`、`position()`、`getNavigation()`、`getLookControl()`、`getTarget()`、`swing(...)` 等服务端方法 |
| `args` | Gson `JsonObject` 深拷贝 | **不是原生 JS 对象**，读取字段请使用 Gson API（如 `args.has('speed')`、`args.get('speed').getAsDouble()`、`args.getAsJsonArray(...)`） |
| `context` | `GoalCreationContext` | 提供 `context.query`（当前含 `targetWithin(distance)`）与 `context.createSkillController(def)`；**控制器必须在工厂函数返回前创建**，工厂返回后 `context` 会被锁定 |

#### 框架对回调的精确包装顺序

`ScriptGoalFactory` 会把返回对象包装成 `ParameterizedGoal`，实际执行顺序如下：

1. **`canUse()`**：先判断 `!entity.isRemoved`，实体有效时再调用脚本 `canUse()`。
2. **`start()`**：先将本 Goal 创建的全部 `SkillController` 设为 `enabled = true`，再调用脚本 `start()`。
3. **`tick()`**：**先推进全部技能控制器**（`controller.advance()`，到期时间轴 `storyteller:emit` 事件会先于脚本 `tick()` 执行），若实体仍存活再调用脚本 `tick()`。
4. **`stop()`**：在 `try / finally` 块中先调用脚本 `stop()`，随后强制将全部控制器设为 `enabled = false` 并调用 `controller.stop()`——即使脚本 `stop()` 抛出异常，也不会残留播放中的动画或未取消的时间轴事件。

---

## 实战一：定点巡逻 Goal（带 `args` 解析与导航清理）

下面实现一个支持在 NPC JSON 中配置多个巡逻坐标与停留时间的 `myrpg:patrol` Goal。

### 1. 脚本注册：`data/myrpg/scripts/goals.mjs`

```js
export function registerGoals(config) {
  config.registerGoal('myrpg:patrol', (entity, args) => {
    const speed = args.has('speed') ? args.get('speed').getAsDouble() : 0.7
    const pauseTicks = args.has('pauseTicks') ? args.get('pauseTicks').getAsInt() : 40
    const rawPoints = args.getAsJsonArray('points')

    const waypoints = []
    for (let i = 0; i < rawPoints.size(); i++) {
      const p = rawPoints.get(i).getAsJsonArray()
      waypoints.push({
        x: p.get(0).getAsDouble(),
        y: p.get(1).getAsDouble(),
        z: p.get(2).getAsDouble()
      })
    }

    let currentIndex = 0
    let waitRemaining = 0

    return {
      flags: ['MOVE'],
      requiresUpdateEveryTick: true,

      canUse() {
        return waypoints.length > 0 && entity.getTarget() === null
      },

      canContinueToUse() {
        return entity.getTarget() === null
      },

      start() {
        waitRemaining = 0
        const target = waypoints[currentIndex]
        entity.getNavigation().moveTo(target.x, target.y, target.z, speed)
      },

      tick() {
        if (waitRemaining > 0) {
          waitRemaining--
          if (waitRemaining === 0) {
            currentIndex = (currentIndex + 1) % waypoints.length
            const next = waypoints[currentIndex]
            entity.getNavigation().moveTo(next.x, next.y, next.z, speed)
          }
          return
        }

        const target = waypoints[currentIndex]
        const dx = entity.getX() - target.x
        const dz = entity.getZ() - target.z
        if (dx * dx + dz * dz < 1.5 || entity.getNavigation().isDone()) {
          entity.getNavigation().stop()
          waitRemaining = pauseTicks
        }
      },

      stop() {
        entity.getNavigation().stop()
        waitRemaining = 0
      }
    }
  })
}
```

### 2. 注册入口与 NPC 配置

在 `data/storyteller/settings.json` 中启用：

```json
{
  "defaultAudienceSelector": "@s",
  "load": [
    "myrpg:registerGoals"
  ]
}
```

在卫兵 NPC JSON 中使用（与更高优先级的战斗 Goal 协同工作）：

```json
"goals": [
  { "type": "minecraft:float", "priority": 0, "args": {} },
  { "type": "minecraft:melee_attack", "priority": 1, "args": { "speedModifier": 1.1 } },
  {
    "type": "myrpg:patrol",
    "priority": 2,
    "args": {
      "speed": 0.65,
      "pauseTicks": 60,
      "points": [
        [10.5, 64.0, -4.5],
        [24.5, 64.0, -4.5],
        [24.5, 64.0, 12.5]
      ]
    }
  },
  { "type": "minecraft:hurt_by_target", "priority": 1, "selector": "target", "args": {} }
]
```

**运行效果分析**：
- 平时无敌对目标时，卫兵按 `points` 顺序依次巡逻并在每个点位停留 3 秒（60 刻）；
- 一旦受到攻击，`hurt_by_target` 写入 `entity.target`，`patrol` 的 `canContinueToUse()` 立即返回 `false` 并触发 `stop()` 清空旧路径，同时更高优先级的 `melee_attack`（同占 `MOVE`）接管追击；
- 战斗结束后目标消失，卫兵从上次的 `currentIndex` 继续巡逻。

---

## 进阶实战：结合 `SkillController` 编写多阶段 Boss Goal

如果需要在自定义 Goal 中驱动多个 GeckoLib 技能、实现循环蓄力中途打断派生或双控制器并行叠加，请参阅下一篇专题：[用 `SkillController` 编写高级技能 Goal](/advanced/skill-controller-goal)。

---

## 常见陷阱与排错清单

1. **忘记声明 `flags`**：两个同时操作 `Navigation` 或 `LookControl` 的 Goal 若不声明 `MOVE` / `LOOK`，会在同刻互相覆盖路径与视角，导致 NPC 原地抽搐。
2. **用 JS 属性语法读 `args`**：`args` 是 Java 侧的 `com.google.gson.JsonObject`，不是普通 JS 对象，直接写 `args.speed` 会得到 `undefined`；请使用 `args.has(...)`、`args.get(...).getAsDouble()` 等方法。
3. **在 `start()` / `tick()` 中创建控制器**：`context.createSkillController` 只能在工厂函数同步返回前调用，之后调用会抛出 `Create controllers in the goal factory`。
4. **忽略重载带来的实例重建**：`/reload` 成功后，`Character` 检测到模板变化会自动停止旧 Goal 并重新调用工厂，所有闭包内的临时状态与技能冷却都会重置（但角色物品栏保持不变）。
5. **在 `canUse()` 中执行高开销逻辑**：`canUse()` 会被高频轮询，避免在其中做大范围实体遍历或频繁执行命令；需要限频时维护简单的 tick 计数器即可。

更多字段约束与 API 签名请参阅[NPC、行为与技能参考](/reference/npc)。
