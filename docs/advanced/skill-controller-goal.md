# 用 `SkillController` 编写高级技能 Goal

阅读本章前，建议先熟悉[MC Goal 系统与自定义 Goal](/advanced/custom-goals) 中的调度模型与工厂生命周期。

内置的 `storyteller:use_skill` 适合声明式的单控制器状态机；但遇到以下场景时，直接在自定义 JS Goal 中驱动 `SkillController` 会清晰得多：

- **可复用技能框架**：一套 Goal 脚本复用到多个 Boss，技能表与冷却从 NPC JSON 的 `args.controller` 注入；
- **多控制器并行叠加**：例如主攻击动作与半血狂暴光环互不打断、同时播放；
- **动态连招与中途取消**：蓄力循环中途按目标距离、血量或阶段动态决定派生技能，目标脱战时主动收招。

---

## `SkillController` 与 `SkillPlayback` 核心机制

通过 `context.createSkillController(definition)` 在 Goal 工厂内创建控制器（要求 NPC 配置了 `model.gecko`）。`definition` 既可以是来自 `args.getAsJsonObject(...)` 的 Gson `JsonObject`，也可以是普通 JS 对象；`name` 在同一 Goal 内必须非空唯一。

### 关键方法与状态约束

| API | 行为与边界 |
| --- | --- |
| `ctrl.canPlay(alias)` | 仅当控制器当前空闲（`run == null`）、该别名冷却已到期且技能级/别名级 `when` 均通过时返回 `true`。**可在 `canUse()` 中安全调用**。 |
| `ctrl.play(alias)` | 仅在控制器空闲时播放并返回 `SkillPlayback`；若已有技能正在播放或条件不满足，返回 `null`。 |
| `ctrl.replace(alias)` | 无论控制器是否空闲，只要条件与冷却满足即中断旧动作并立即播放新技能；条件不满足时**保留旧动作**并返回 `null`。 |
| `ctrl.stop()` | 立即中断当前播放、取消剩余未执行的时间轴事件并结束客户端动画（冷却不重置）。 |
| `playback.isPlaying()` | 正在播放中返回 `true`。 |
| `playback.isFinished()` | 非循环技能自然播完返回 `true`。 |
| `playback.wasInterrupted()` | 被 `stop()`、`replace()` 或跳帧保护中断返回 `true`。 |

需要注意三条容易踩坑的运行时约束：

1. **`enabled` 门禁**：`play()` 与 `replace()` 只能在 Goal 处于运行态时调用（即 `start()` 或 `tick()` 内）。在 `canUse()` 或 `stop()` 中调用会抛出 `Cannot start a skill outside a running goal`。
2. **创建控制器即强制逐刻更新**：只要工厂里调用过 `createSkillController`，`ParameterizedGoal` 会自动启用 `requiresUpdateEveryTick = true`，并在每个 `tick()` 中**先推进全部控制器**（触发到期 `storyteller:emit` 回调）再执行脚本 `tick()`。
3. **`t = 0` 立即执行**：调用 `play()` / `replace()` 时会立刻同步推进一次，因此 `timeline` 中 `"0.0"` 的事件会在 `play()` / `replace()` 返回前执行完毕。

---

## 完整实战：多阶段 Boss「遗迹守卫者（`myrpg:warden`）」

下面实现一个完整的精英 Boss 战斗 Goal `myrpg:warden_combat`，串联起 4 个关键设计：
- 主攻击控制器从 NPC JSON 的 `args.controller` 注入；
- 第二个独立控制器 `aura` 在血量跌破 50% 时叠加播放狂暴光环，同时缩短蓄力时长；
- 循环蓄力 `charge` 结束后用 `replace()` 打断并按目标距离动态派生近身横扫（`cleave`）或突进重斩（`lunge`）；
- 目标死亡或逃出脱战距离时主动 `stop()` 收招。

### 1. 动画时间轴：`data/myrpg/animation/entity/warden.animation.json`

```json
{
  "format_version": "1.8.0",
  "animations": {
    "charge": {
      "loop": true,
      "animation_length": 1.0,
      "timeline": {
        "0.0": "storyteller:emit charge_pulse",
        "0.5": "storyteller:emit charge_pulse"
      }
    },
    "cleave": {
      "animation_length": 0.9,
      "timeline": {
        "0.45": "storyteller:emit cleave_hit"
      }
    },
    "lunge": {
      "animation_length": 1.1,
      "timeline": {
        "0.2": "storyteller:emit lunge_dash",
        "0.55": "storyteller:emit lunge_slam"
      }
    },
    "enrage_aura": {
      "loop": true,
      "animation_length": 1.0,
      "timeline": {
        "0.0": "storyteller:emit aura_tick"
      }
    }
  }
}
```

### 2. 注册技能与高级 Goal：`data/myrpg/scripts/warden.mjs`

```js
function runCommand(entity, cmd) {
  const server = entity.level().getServer()
  if (!server) return
  server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd)
}

export function registerWarden(config) {
  // 1. 注册 4 个技能及其时间轴事件回调
  config.registerSkill('myrpg:warden_charge', {
    clip: 'charge',
    playback: 'loop',
    events: {
      charge_pulse(entity) {
        const p = entity.position()
        runCommand(entity, `particle minecraft:enchant ${p.x()} ${p.y() + 1.2} ${p.z()} 0.6 0.6 0.6 0.2 18`)
      }
    }
  })

  config.registerSkill('myrpg:warden_cleave', {
    clip: 'cleave',
    playback: 'once',
    events: {
      cleave_hit(entity) {
        const target = entity.getTarget()
        if (target && target.isAlive() && entity.distanceToSqr(target) <= 16.0) {
          entity.doHurtTarget(entity.level(), target)
        }
        const p = entity.position()
        runCommand(entity, `particle minecraft:sweep_attack ${p.x()} ${p.y() + 1.0} ${p.z()} 1.2 0.2 1.2 0 6`)
      }
    }
  })

  config.registerSkill('myrpg:warden_lunge', {
    clip: 'lunge',
    playback: 'once',
    events: {
      lunge_dash(entity) {
        const target = entity.getTarget()
        if (!target) return
        const dx = target.getX() - entity.getX()
        const dz = target.getZ() - entity.getZ()
        const len = Math.hypot(dx, dz) || 1
        entity.setDeltaMovement((dx / len) * 0.9, 0.25, (dz / len) * 0.9)
      },
      lunge_slam(entity) {
        const p = entity.position()
        runCommand(entity, `particle minecraft:explosion ${p.x()} ${p.y() + 0.3} ${p.z()} 1.0 0.2 1.0 0 4`)
        const target = entity.getTarget()
        if (target && target.isAlive() && entity.distanceToSqr(target) <= 20.25) {
          entity.doHurtTarget(entity.level(), target)
        }
      }
    }
  })

  config.registerSkill('myrpg:warden_enrage_aura', {
    clip: 'enrage_aura',
    playback: 'loop',
    events: {
      aura_tick(entity) {
        const p = entity.position()
        runCommand(entity, `particle minecraft:soul_fire_flame ${p.x()} ${p.y() + 1.0} ${p.z()} 0.5 0.8 0.5 0.02 10`)
      }
    }
  })

  // 2. 注册使用双 SkillController 的战斗 Goal
  config.registerGoal('myrpg:warden_combat', (entity, args, context) => {
    const engageRange = args.has('engageRange') ? args.get('engageRange').getAsDouble() : 7.5
    const meleeRange = args.has('meleeRange') ? args.get('meleeRange').getAsDouble() : 3.2
    const leashRange = args.has('leashRange') ? args.get('leashRange').getAsDouble() : 12.0
    const chargeTicks = args.has('chargeTicks') ? args.get('chargeTicks').getAsInt() : 30

    // 主攻击控制器直接读取 NPC JSON 的 args.controller，便于不同 Boss 变体复用
    const attackCtrl = context.createSkillController(args.getAsJsonObject('controller'))

    // 第二控制器：血量 <= 50% 时叠加播放狂暴光环
    const auraCtrl = context.createSkillController({
      name: 'aura',
      skills: {
        enrage: {
          id: 'myrpg:warden_enrage_aura',
          when: 'entity.getHealth() <= entity.getMaxHealth() * 0.5'
        }
      }
    })

    let phase = 'idle'
    let elapsedCharge = 0
    let attackPlayback = null
    let auraPlayback = null

    return {
      flags: ['MOVE', 'LOOK'],
      interruptible: false,

      canUse() {
        return context.query.targetWithin(engageRange) && attackCtrl.canPlay('charge')
      },

      start() {
        entity.getNavigation().stop()
        phase = 'charging'
        elapsedCharge = 0
        attackPlayback = attackCtrl.play('charge')
        if (auraCtrl.canPlay('enrage')) {
          auraPlayback = auraCtrl.play('enrage')
        }
      },

      canContinueToUse() {
        return phase !== 'done' && attackPlayback !== null && !attackPlayback.wasInterrupted()
      },

      tick() {
        const target = entity.getTarget()
        if (!target || !target.isAlive() || !context.query.targetWithin(leashRange)) {
          attackCtrl.stop()
          phase = 'done'
          return
        }

        entity.getLookControl().setLookAt(target, 30.0, 30.0)

        // 战斗途中掉到半血以下时即时叠加光环
        if (!auraPlayback && auraCtrl.canPlay('enrage')) {
          auraPlayback = auraCtrl.play('enrage')
        }

        if (phase === 'charging') {
          elapsedCharge++
          const isEnraged = entity.getHealth() <= entity.getMaxHealth() * 0.5
          const needed = isEnraged ? Math.floor(chargeTicks * 0.6) : chargeTicks
          if (elapsedCharge < needed) return

          // 打断循环蓄力，按当前距离派生横扫或突进
          const finisher = context.query.targetWithin(meleeRange) ? 'cleave' : 'lunge'
          const next = attackCtrl.replace(finisher)
          if (!next) {
            attackCtrl.stop()
            phase = 'done'
            return
          }
          attackPlayback = next
          phase = 'finisher'
          return
        }

        if (phase === 'finisher' && attackPlayback.isFinished()) {
          phase = 'done'
        }
      },

      stop() {
        phase = 'idle'
        elapsedCharge = 0
        attackPlayback = null
        auraPlayback = null
      }
    }
  })
}
```

### 3. 注册入口与 NPC 配置

在 `data/storyteller/settings.json` 中启用：

```json
{
  "defaultAudienceSelector": "@s",
  "load": [
    "myrpg:registerWarden"
  ]
}
```

在 `data/myrpg/npc/warden.json` 中组合 `myrpg:warden_combat` 与原版追击、索敌 Goal：

```json
{
  "name": "&c遗迹守卫者",
  "model": {
    "gecko": {
      "geometry": "myrpg:entity/warden",
      "texture": "myrpg:textures/entity/warden.png",
      "animations": "myrpg:entity/warden"
    }
  },
  "damageable": true,
  "attributes": {
    "minecraft:max_health": 120.0,
    "minecraft:attack_damage": 10.0,
    "minecraft:movement_speed": 0.28
  },
  "goals": [
    { "type": "minecraft:float", "priority": 0, "args": {} },
    {
      "type": "myrpg:warden_combat",
      "priority": 1,
      "args": {
        "engageRange": 7.5,
        "meleeRange": 3.2,
        "leashRange": 12.0,
        "chargeTicks": 30,
        "controller": {
          "name": "attack",
          "skills": {
            "charge": { "id": "myrpg:warden_charge", "cooldownTicks": 100 },
            "cleave": { "id": "myrpg:warden_cleave" },
            "lunge": { "id": "myrpg:warden_lunge", "cooldownTicks": 40 }
          }
        }
      }
    },
    { "type": "minecraft:melee_attack", "priority": 2, "args": { "speedModifier": 1.0 } },
    { "type": "minecraft:hurt_by_target", "priority": 1, "selector": "target", "args": {} },
    {
      "type": "minecraft:nearest_attackable_target",
      "priority": 2,
      "selector": "target",
      "args": { "targetType": "minecraft:player" }
    }
  ]
}
```

---

## 设计拆解与最佳实践

1. **用 `args.controller` 实现配置与逻辑分离**：
   把技能 ID、冷却时长与 `when` 条件保留在 NPC JSON 中，Goal 脚本只关心招式别名（`charge`/`cleave`/`lunge`）与战斗节奏，同一份脚本即可复用于普通精英、狂暴变体或不同副本 Boss。
2. **用 `replace()` 处理循环中断与无缝派生**：
   `charge` 是 `loop` 动画，永远不会自然结束，因此不能用 `play()`（控制器非空闲时会直接返回 `null`）。`replace()` 会原子地中断旧播放、取消剩余关键帧并立即切入新动作；如果 `lunge` 恰好在冷却中导致 `replace('lunge')` 返回 `null`，示例显式做了降级收招处理，避免 Boss 永久卡在蓄力状态。
3. **双控制器并行与自动清理**：
   `attackCtrl` 与 `auraCtrl` 拥有不同的 `name`，客户端 GeckoLib 会同时叠加两路动画；Goal 结束时无需在 `stop()` 中逐个调用 `ctrl.stop()`，`ParameterizedGoal.stop()` 的 `finally` 块会确保全部控制器被禁用并停止。
4. **与原版 `melee_attack` 的优先级接力**：
   `charge` 冷却期间 `warden_combat.canUse()` 返回 `false`，较低优先级的 `melee_attack`（`priority: 2`）自动接管常规追击与普攻；一旦冷却转好且目标进入 `engageRange`，`warden_combat`（`priority: 1`）抢占 `MOVE`/`LOOK` 并凭借 `interruptible: false` 完整演完连招。

更多技能时间轴换算与 `SkillController` 完整接口见[NPC、行为与技能参考](/reference/npc)。
