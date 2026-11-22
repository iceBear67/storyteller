# NPC 动画与技能演出

如果你希望 NPC 拥有 Blockbench 制作的专属 3D 模型、流畅的待机/施法/攻击动作，并在动作播到特定帧时精准触发粒子、音效或技能判定，Storyteller 通过 **GeckoLib 模型 + 时间轴事件 + `storyteller:use_skill`** 提供了一整套开箱即用的方案。

## 准备 GeckoLib 模型与动画文件

一个带动画的 GeckoLib NPC 需要 3 个文件：

| 文件类型 | 存放路径 |
| --- | --- |
| 几何模型（`.geo.json`） | `assets/<命名空间>/geckolib/models/<路径>.geo.json` |
| 贴图（`.png`） | `assets/<命名空间>/textures/<路径>.png` |
| 动画文件（`.animation.json`） | **`data/<命名空间>/animation/<路径>.animation.json`** |

注意动画文件放在 **`data/`（数据包）** 下即可——服务端需要读取动画长度和时间轴事件，而 `stc` 在同步构建时会自动把它复制到资源包的 `assets/<命名空间>/geckolib/animations/` 中，你只需维护一份文件就能保证双端完全同步。

然后在 NPC JSON 中把 `model` 设为 `gecko`（三个字段必填）：

```json
"model": {
  "gecko": {
    "geometry": "myrpg:entity/keeper",
    "texture": "myrpg:textures/entity/keeper.png",
    "animations": "myrpg:entity/keeper"
  }
}
```

> 动画 ID 会自动去掉 `animation/` 前缀、`.json` 及末尾的 `.animation` / `.animations`，所以 `data/myrpg/animation/entity/keeper.animation.json` 对应的就是 `myrpg:entity/keeper`。

## 第一种技能：纯动画技能（JSON）

如果某个动作只需要播放动画（例如循环待机、挥手致意），不需要在半途触发服务端逻辑，直接在 `data/<命名空间>/skill/` 下写一个 JSON 即可。

例如创建 `data/myrpg/skill/keeper_idle.json`（技能 ID 为 `myrpg:keeper_idle`）：

```json
{
  "clip": "idle",
  "playback": "loop"
}
```

- `clip`（必填）：对应 `.animation.json` 中 `animations` 下的片段名（且 `animation_length` 必须大于 0）。
- `playback`（可选）：`"once"`（默认，播一次结束）或 `"loop"`（循环播放）。
- `when`（可选）：JS 条件表达式，满足时才允许播放。

## 第二种技能：带时间轴事件的技能（JS）

如果你想让动作在**播到第 0.8 秒的瞬间**喷出火焰粒子、播放音效或对前方造成伤害，只需要两步：

### 1. 在动画的 `timeline` 里埋下信号

在 `data/myrpg/animation/entity/keeper.animation.json` 的对应片段里写入 `storyteller:emit <事件名>`：

```json
{
  "format_version": "1.8.0",
  "animations": {
    "idle": {
      "loop": true,
      "animation_length": 2.0
    },
    "kindle": {
      "animation_length": 1.6,
      "timeline": {
        "0.8": "storyteller:emit ignite"
      }
    }
  }
}
```

### 2. 用 `config.registerSkill` 绑定事件逻辑

在 `data/myrpg/scripts/skills.mjs` 中注册该技能，并把该函数加入 `data/storyteller/settings.json` 的 `load` 数组：

```js
export function registerSkills(config) {
  config.registerSkill('myrpg:keeper_kindle', {
    clip: 'kindle',
    playback: 'once',
    events: {
      ignite(entity) {
        const server = entity.level().getServer()
        if (!server) return
        const pos = entity.position()
        const cmd = `particle minecraft:flame ${pos.x()} ${pos.y() + 1.5} ${pos.z()} 0.4 0.4 0.4 0.02 25`
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd)
      }
    }
  })
}
```

这段代码的最终效果是：每当 NPC 播放 `myrpg:keeper_kindle` 动画走到 `0.8` 秒时，服务端自动在 NPC 头顶 1.5 格处喷出一团火焰粒子，与客户端举手动作精确合拍。

## 用 `storyteller:use_skill` 编排多动作切换

光有技能还不够，我们需要告诉 NPC「什么时候播待机、什么时候播点火、播完之后去哪」。Storyteller 内置的 **`storyteller:use_skill`** Goal 可以直接在 NPC JSON 里把多个技能串成一套自动切换的演出流程。

来看一个完整的配置示例：

```json
{
  "type": "storyteller:use_skill",
  "priority": 2,
  "args": {
    "entry": "idle",
    "controller": {
      "name": "main",
      "skills": {
        "idle": { "id": "myrpg:keeper_idle" },
        "kindle": { "id": "myrpg:keeper_kindle", "cooldownTicks": 60 }
      }
    },
    "states": {
      "idle": {
        "play": "idle",
        "transitions": [
          {
            "to": "kindle",
            "when": "entity.getTags().contains('kindling')"
          }
        ]
      },
      "kindle": {
        "play": "kindle",
        "transitions": [
          {
            "to": "idle",
            "when": "playback.isFinished()"
          }
        ]
      }
    }
  }
}
```

逐块看清这段配置的意图和最终效果：

1. **`controller`（技能清单与冷却）**：
   给这组动画控制器起名 `"main"`，并声明它能用到的技能别名：`idle` 对应 `myrpg:keeper_idle`，`kindle` 对应 `myrpg:keeper_kindle` 且自带 `60` 刻（3 秒）冷却，防止短时间内重复触发。
2. **`entry: "idle"`（初始状态）**：
   NPC 刚生成或开始执行这个 Goal 时，默认进入 `idle` 状态，开始循环播放待机动画。
3. **`states` 与 `transitions`（状态与切换条件）**：
   - 在 `idle` 状态下，每游戏刻检查一次转换条件：只要发现 NPC 身上被贴了原版标签 `kindling`，就立刻切入 `kindle` 状态并播放点火动画；
   - 在 `kindle` 状态下，等点火动画自然播完（`playback.isFinished()` 为真），就自动切回 `idle` 继续待机。

这样做的好处是，你可以在任意对话脚本里用原版 `/tag` 精准遥控 NPC 演戏：

```dialog
[tag @e[type=storyteller:character,distance=..16,limit=1,sort=nearest] add kindling]
[wait 35]
[tag @e[type=storyteller:character,distance=..16,limit=1,sort=nearest] remove kindling]
```

如果做的是战斗 Boss，还可以把 `when` 写成 `query.targetWithin(4.0)`（目标进入 4 格内就挥砍）来衔接原版的索敌 Goal。

::: details 进阶说明：时间轴换算、`when` 环境与脚本中控制技能
- **时间轴换算**：动作始于刻 `S`，时间点 `t` 秒的事件在 `S + ceil(t * 20)` 刻于服务端执行；`t = 0` 立即执行；中断动作会取消剩余未触发事件。
- **`when` 求值环境**：与对话条件独立，提供 `(entity, query, controller, playback)` 四个变量，支持 `query.targetWithin(distance)`、`playback.isPlaying()`、`playback.isFinished()`、`playback.wasInterrupted()`。
- **在自定义 JS Goal 中驱动技能**：如果 `use_skill` 的配置形式不够灵活，可以在自定义 JS Goal 中通过 `context.createSkillController(...)` 创建控制器，手动调用 `play(alias)`、`replace(alias)` 与 `stop()`。完整实战案例见进阶教程[用 `SkillController` 编写高级技能 Goal](/advanced/skill-controller-goal)，全部字段与 API 见[NPC、行为与技能参考](/reference/npc)。
:::

到此为止，Storyteller 的所有核心模块都已介绍完毕。下一章我们从一个地图作者的视角出发，完整走一遍**《旧灯塔的火种》**的构思、搭建与打磨全过程！
