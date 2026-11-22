# 实战案例：旧灯塔的火种

> **Learn by Example**：这一章不从零散文件讲起，而是以一位 RPG 地图作者的真实开发顺序，分享从**构思任务 → 先搭纯文本骨架 → 接入地图触发器 → 完善道具与结算 → 最后打磨 NPC 技能演出**的全过程与设计取舍。

我们要做的迷你任务叫**《旧灯塔的火种》**（命名空间 `lighthouse`）：风暴吹灭了港口的旧灯塔，玩家走进庭院遇到守塔人老陈，接受委托去东边礁石祭坛取回「余烬提灯」，最后回来帮老陈重燃火盆并领取报酬。

---

## 第一步：先画玩家体验，再决定拆成哪些组件

动手建文件之前，先站在玩家视角把完整体验拆成四个节拍，再反推每一步最适合用什么组件，避免为了炫技硬塞功能：

| 玩家体验节拍 | 需要发生什么 | 选用组件与原因 |
| --- | --- | --- |
| 1. 踏入灯塔庭院 | 自动弹出一段大雾氛围旁白和老陈的招呼（只播一次） | `collision_trigger` + `courtyard.txt`（适合无打断的环境引入） |
| 2. 找老陈接任务 | 聊清背景，让玩家自由决定先打听还是直接接单 | `keeper.txt`（`expect`+`wait` 选择题 + `repeatable` 可选背景） |
| 3. 去礁石祭坛取火种 | 打破海晶灯拿到「余烬提灯」，拿在手里右键能看线索 | `block_trigger` + 自定义物品 `lighthouse:ember_lantern` |
| 4. 回灯塔复命 | 老陈举手点燃火盆冒出火花、发金币并播报全服点亮人数 | GeckoLib NPC + `storyteller:use_skill` + `rewards.mjs` |

### 设计状态键：克制、好记、一眼看懂

任务线本身是单向推进的，所以**只用一个状态键 `quest_lighthouse`** 表达全部阶段就够了：

- 未设置（`== null`）：没接过任务
- `1`：已接任务，正在找火种
- `2`：已拿到余烬提灯，待复命
- `3`：任务已完成

除此之外，再多设两个边界清晰的小状态：
- `visited_lighthouse`（玩家布尔值）：专门管「踏入庭院开场白只播一次」，不和主线进度混在一起——即使玩家先在庭院晃了一圈没接任务，也不会每次路过都重播开场白；
- `world_lighthouse_lit_count`（全局数值）：记录全服共有多少旅人点亮过灯塔，给联机玩家增加一点世界共鸣。

---

## 第二步：先搭主线骨架——用纯文本跑通全部对话

做 RPG 地图一个非常省时间的习惯是：**先不要急着做模型、贴图和粒子，先把核心对话脚本写出来，用 `/st goto` 把所有分支和状态流转跑通**。

老陈是整个任务的枢纽，我们在 `data/lighthouse/dialog/keeper.txt` 的最开头只放四行分流——每次玩家和老陈对话，剧本先看一眼 `quest_lighthouse` 的值，直接跳进对应阶段：

```dialog
# 入口：按任务阶段分流，保证任何时候回来都能接上
(quest_lighthouse == null) [goto offer]
(quest_lighthouse == 1) [goto remind]
(quest_lighthouse == 2) [goto complete]
(quest_lighthouse == 3) [goto after]
```

接着设计接任务段落 `offer`。这里有一个小取舍：**不要把冗长的世界观设定强塞进必读台词**，而是把「灯塔来历」做成带 `repeatable;` 的可选提问——想了解背景的玩家可以点，只想速通的玩家可以直接接任务走人：

```dialog
--- offer
守塔人老陈: 唉，昨晚一场风暴把塔顶的星火吹灭了。
守塔人老陈: 东边礁石祭坛里还留着一盏备用火种，只是我这把老骨头走不动了……
[expect accept ask_more decline]
&a▶ 交给我吧，我去取火种 [goto accept]
&e▶ 这座灯塔有什么来历？ [repeatable; goto ask_more]
&7▶ 我只是路过，待会儿再说 [goto decline]
[wait]

--- ask_more
守塔人老陈: 这塔守了港口一百年，只要火盆亮着，雾里的船就不会迷路。
# 故意不写 return all，听完自动回到上面的菜单

--- accept
[set quest_lighthouse 1]
守塔人老陈: 多谢你了！沿着东边海岸走到礁石祭坛，打破那块发光的海晶灯就能取出火种。
[return all]

--- decline
守塔人老陈: 雾还没散，你想帮忙的话我一直都在这儿。
[return all]
```

再顺手把 `remind`（进度 1 提醒）、`complete`（进度 2 复命，演出命令稍后补上）和 `after`（进度 3 寒暄）补全。这时直接进游戏用 `/st goto keeper:keeper` 配合手动 `/state set quest_lighthouse 2` 就能把所有分支测完，有问题几秒就能改好。

> **[截图占位]**：在 VS Code 中编写 `keeper.txt` 时的语法高亮与游戏聊天栏里的选项菜单效果。

---

## 第三步：把剧情落到地图场景里

对话骨架跑顺后，再把玩家在地图里的行为接进来。

### 1. 庭院入口：氛围先声夺人
在庭院门口放一个 `collision_trigger`，触发简短的 `courtyard.txt`（两句话交代海风、熄灭的火盆与老陈的招呼）。记得用 `check !visited_lighthouse` 挡在前面，避免重进存档或路过时重复播放：

```mcfunction
/summon storyteller:collision_trigger ~ ~ ~ {
  x1: -3.0, y1: 0.0, z1: -3.0,
  x2:  3.0, y2: 3.0, z2:  3.0,
  enter: "check !visited_lighthouse; set visited_lighthouse true; goto courtyard:courtyard"
}
```

### 2. 礁石祭坛：防跳步设计
在海晶灯位置放一个 `block_trigger`。这里必须加一句 **`check quest_lighthouse == 1`**：如果玩家在接任务前乱逛把海晶灯敲了，不会误触发拿到火种的剧情，避免状态乱序：

```mcfunction
/summon storyteller:block_trigger ~ ~ ~ {
  runBreak: "check quest_lighthouse == 1; set quest_lighthouse 2; goto reef:found_ember"
}
```

> **[截图占位]**：开启 `/st debug` 俯瞰灯塔庭院与礁石祭坛，清晰看到红色区域触发器、蓝色方块触发器与 NPC 包围盒的位置关系。

---

## 第四步：做核心道具与奖励结算闭环

### 为什么把「余烬提灯」做成带交互的自定义物品？

拿到火种时，`reef:found_ember` 会用 `/st give @s lighthouse:ember_lantern 1` 发放自定义物品。设计 `data/lighthouse/item/ember_lantern.json` 时我们做了两处贴心处理：

```json
{
  "base": "minecraft:lantern",
  "model": "lighthouse:ember_lantern",
  "components": {
    "minecraft:custom_name": {"text": "余烬提灯", "color": "gold", "italic": false},
    "minecraft:enchantment_glint_override": true,
    "storyteller:use": {
      "commands": "goto reef:inspect_lantern",
      "cancel": true
    }
  }
}
```

1. **防手滑**：底物是原版灯笼，加上 `"cancel": true` 后玩家右键不会把它误摆到地上弄丢；
2. **随身提示器**：右键触发 `reef:inspect_lantern`，根据 `quest_lighthouse` 的值给出不同描述——交任务前提示「余烬指向灯塔方向」，交完后变成「只剩一点微温余灰」，让道具本身也参与叙事。

```dialog
# data/lighthouse/dialog/reef.txt
--- found_ember
[st give @s lighthouse:ember_lantern 1]
[playsound minecraft:item.firecharge.use master @s]
一缕微弱却温热的金红火苗跃进了提灯之中。
看来这就是老陈一直在找的火种了，快带回灯塔吧。

--- inspect_lantern
(quest_lighthouse == 2) 提灯里的余烬正微微跳动，指向灯塔的方向。
(quest_lighthouse != 2) 提灯里只剩下一点微温的余灰。
```

同时还可以顺手在 `data/lighthouse/recipe/bright_lantern.json` 里用 `#lighthouse:ember_lantern` 写一个后续升级配方，让任务道具在通关后仍有收集或合成价值。

### 把奖励结算抽进 `.mjs` 脚本

复命时要同时做三件事：算金币、把个人任务设为 `3`、把全服点亮次数加 `1`。把它写成 `data/lighthouse/scripts/rewards.mjs` 里的一个独立函数，好处是**把数值规则和台词文本分开**——以后想调奖励倍率、加首通加成，只改这一个文件就行：

```js
export function settleLighthouse({ player, global, param }) {
  const reward = param.bonus ? 120 : 80
  player.coins = (player.coins ?? 0) + reward
  player.quest_lighthouse = 3
  global.world_lighthouse_lit_count = (global.world_lighthouse_lit_count ?? 0) + 1
  return reward
}
```

---

## 第五步：最后打磨演出——请出守塔人老陈与点火动画

前面四步已经是一个完全可玩的任务了。最后我们给高潮桥段加上视觉表现：让老陈拥有 GeckoLib 3D 模型、平时循环待机，并在玩家交差那一刻举手点燃火盆、在举手瞬间（第 `0.8` 秒）喷出一团火焰粒子。

### 关键技巧：怎么在对话剧本里精准遥控 NPC 放技能？

老陈的 `storyteller:use_skill`（位于 `data/lighthouse/npc/keeper.json`）只需要两个状态：`idle` 和 `kindle`。我们用原版**实体标签**作为剧本和 NPC 技能之间的「遥控开关」：

- 在 `idle` 的转换条件里写 `"when": "entity.getTags().contains('kindling')"`；
- 在 `kindle` 的转换条件里写 `"when": "playback.isFinished()"`，播完自动回待机。

回到 `keeper.txt` 的 `complete` 段，只需在台词后面用三条命令遥控老陈——贴标签启动点火动画 → `wait 35` 等 1.6 秒动作演完 → 撕标签，再接上奖励结算与范围播报：

```dialog
--- complete
守塔人老陈: 你真的把余烬提灯带回来了！快让我来重燃火盆！
[tag @e[type=storyteller:character,distance=..16,limit=1,sort=nearest] add kindling]
[wait 35]
[tag @e[type=storyteller:character,distance=..16,limit=1,sort=nearest] remove kindling]
[st run lighthouse:settleLighthouse {bonus: 1b}]
[playsound minecraft:ui.toast.challenge_complete master @s]
守塔人老陈: 火重新燃起来了！收下这笔报酬吧，你现在一共有 &e$get coins$&r 枚金币。
全服已有 &6$get global world_lighthouse_lit_count$&r 位旅人点亮过这座灯塔。 @a[distance=..32]
[return all]
```

这样，台词推进、NPC 举手、第 0.8 秒的火焰粒子爆炸、挑战完成音效和金币播报就严丝合缝地卡在同一个节拍上了。最后在屋檐下放置老陈：

```mcfunction
/summon storyteller:character ~ ~ ~ {npc: "lighthouse:keeper"}
```

> **[截图占位]**：守塔人老陈触发点火动作并喷出火焰粒子的瞬间，以及聊天栏里的金币和全服计数播报。

---

## 完整工程目录与其余配套文件

如果你想在本地完整复现这个案例，下面折叠了工程目录结构以及正文中未全文贴出的其余配套文件（`pack.mcmeta`、`settings.json`、`courtyard.txt`、动画、技能、NPC 与配方 JSON）：

::: details 展开查看完整目录与全部配套文件

### 目录结构

```text
lighthouse-demo/
├── pack.mcmeta
├── assets/lighthouse/
│   ├── items/ember_lantern.json
│   ├── textures/entity/keeper.png
│   └── geckolib/models/entity/keeper.geo.json
└── data/
    ├── storyteller/settings.json
    └── lighthouse/
        ├── animation/entity/keeper.animation.json
        ├── skill/keeper_idle.json
        ├── npc/keeper.json
        ├── item/ember_lantern.json
        ├── recipe/bright_lantern.json
        ├── scripts/setup.mjs
        ├── scripts/rewards.mjs
        └── dialog/
            ├── courtyard.txt
            ├── reef.txt
            └── keeper.txt
```

### `pack.mcmeta`

```json
{
  "pack": {
    "description": "实战案例：旧灯塔的火种",
    "resourcepack": { "min_format": [97, 1], "max_format": [97, 1] },
    "datapack": { "min_format": [121, 0], "max_format": [121, 0] }
  }
}
```

### `data/storyteller/settings.json`

```json
{
  "defaultAudienceSelector": "@s",
  "load": [
    "lighthouse:registerSkills"
  ]
}
```

### `data/lighthouse/dialog/courtyard.txt`

```dialog
海风卷着咸湿的雾气掠过石阶，高塔顶端的火盆一片漆黑。
守塔人老陈: 那边的小友！大雾天别乱走，快到屋檐下来！
```

### `data/lighthouse/animation/entity/keeper.animation.json`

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

### `data/lighthouse/skill/keeper_idle.json`

```json
{
  "clip": "idle",
  "playback": "loop"
}
```

### `data/lighthouse/scripts/setup.mjs`

```js
export function registerSkills(config) {
  config.registerSkill('lighthouse:keeper_kindle', {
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

### `data/lighthouse/npc/keeper.json`

```json
{
  "name": "&6守塔人老陈",
  "model": {
    "gecko": {
      "geometry": "lighthouse:entity/keeper",
      "texture": "lighthouse:textures/entity/keeper.png",
      "animations": "lighthouse:entity/keeper"
    }
  },
  "voice": "minecraft:entity.villager.ambient",
  "damageable": false,
  "events": {
    "interact": "goto keeper:keeper"
  },
  "goals": [
    {
      "type": "minecraft:look_at_player",
      "priority": 1,
      "args": { "distance": 8.0 }
    },
    {
      "type": "storyteller:use_skill",
      "priority": 2,
      "args": {
        "entry": "idle",
        "controller": {
          "name": "main",
          "skills": {
            "idle": { "id": "lighthouse:keeper_idle" },
            "kindle": { "id": "lighthouse:keeper_kindle", "cooldownTicks": 60 }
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
  ]
}
```

### `data/lighthouse/recipe/bright_lantern.json`

```json
{
  "type": "minecraft:crafting_shapeless",
  "ingredients": [
    "#lighthouse:ember_lantern",
    "minecraft:glowstone_dust"
  ],
  "result": {
    "id": "minecraft:soul_lantern",
    "count": 1
  }
}
```

:::

如果在实际搭图和测试过程中遇到了报错或对话卡住，翻到最后一章[调试与排错](/tutorial/debugging)就能快速定位原因。
