# 自定义物品与配方

开始之前先明确一个重要概念：**Storyteller 的「自定义物品」并不是向 Minecraft 注册了新的物品 ID**，而是用一份可复用的配置去**描述一个带有特定模型、Data Components 与交互行为的原版物品**（底层仍然是 `base` 指定的原版物品，并附带 `storyteller:item` 标记）。

这样做的好处是：你既不需要到处复制又长又难维护的组件 NBT，又能用一个简短的定义 ID 统一对接 `/st give`、NPC 物品栏、合成配方与战利品表；同时也正因为没有注册新的原版物品 ID，发放时需要使用 `/st give` 而不是原版 `/give`。

## 声明一个自定义物品

在 `data/<命名空间>/item/` 下新建 JSON，物品 ID 为 `<命名空间>:<相对 item/ 去掉 .json 的路径>`。

例如创建 `data/myrpg/item/ember_lantern.json`（ID 为 `myrpg:ember_lantern`）：

```json
{
  "base": "minecraft:lantern",
  "model": "myrpg:ember_lantern",
  "components": {
    "minecraft:custom_name": {"text": "余烬提灯", "color": "gold", "italic": false},
    "minecraft:enchantment_glint_override": true,
    "storyteller:use": {
      "commands": "goto items:check_lantern",
      "cancel": true
    }
  }
}
```

物品定义文件严格只包含 3 个字段（完整校验规则见[自定义物品参考](/reference/items)）：

- **`base`**（必填）：底层原版物品 ID（不能为 `minecraft:air`），决定物品的基础堆叠数、工具/食物特性等默认行为。
- **`model`**（必填）：客户端物品模型 ID，对应资源包中的 `assets/<命名空间>/items/<路径>.json`。
- **`components`**（可选）：使用原版 `DataComponentPatch` 格式覆写或追加组件；如果要删除底层物品继承来的某个组件，写 `"!<组件ID>": {}`。注意不要在这里重复写 `minecraft:item_model`（已经由 `model` 字段统一管理）。

这份配置在游戏里的效果是：生成一盏带附魔光效、金色斜体关闭的「余烬提灯」；玩家手持右键时不会把它摆到地上（`"cancel": true` 阻止了原版放置），而是触发对话 `items:check_lantern`。

## 六个交互组件

Storyteller 注册了 6 个专用交互组件，直接写在 `components` 里即可为物品绑定命令序列：

| 组件 ID | 触发时机 | 常见用途 |
| --- | --- | --- |
| `storyteller:use` | 右键使用物品 | 任务道具查看提示、技能卷轴、随身菜单 |
| `storyteller:use_on_block` | 右键点击方块 | 钥匙开门、对祭坛使用信物 |
| `storyteller:use_on_entity` | 右键点击实体 | 对特定生物使用道具 |
| `storyteller:attack_entity` | 左键攻击实体 | 特殊武器触发剧情或状态 |
| `storyteller:attack_block` | 左键开始破坏方块 | 特殊敲击机关 |
| `storyteller:consume` | 食用/饮用完成 | 剧情药水、吃下特殊食物触发回忆 |

每个组件的值结构相同：

```json
{
  "commands": "set drank_potion true; goto tavern:dizzy",
  "cancel": false
}
```

- `commands`（必填）：命令序列，以管理员权限、`@s` 执行，支持 `st`/`state` 短名与 `;` 分隔（JSON 字符串里需要字面分号时写成 `\\;`）。
- `cancel`（可选，默认 `false`）：为 `true` 时取消原版交互效果（例如在 `storyteller:consume` 上设为 `true` 时，读条完成触发命令，但既不会消耗物品也不会触发原版药水/饱食效果）。

## 发放物品与放入 NPC 物品栏

### 使用 `/st give` 发放

在对话脚本、触发器或聊天栏里用 `/st give` 把自定义物品发给玩家：

```mcfunction
/st give @s myrpg:ember_lantern 1
```

如果背包放不下，多余部分会按最大堆叠数拆分并直接掉落在玩家脚边（无拾取延迟，仅归属该玩家）。注意目标选择器必须是玩家选择器（如 `@s`、`@p`、`@a` 或玩家名，不能用 `@e`）。

### 放进 NPC 的初始物品栏

在上一章的 NPC `inventory` 中，只需把 `stack` 换成 `customItem`，就能让 NPC 初始携带着你的自定义物品：

```json
"inventory": [
  { "slot": 0, "customItem": "myrpg:ember_lantern", "count": 1 }
]
```

## 在配方与战利品表中使用 `#<物品ID>`

在原版合成配方和战利品表里，可以直接用 **`#<自定义物品ID>`** 当作原料、产物或掉落物：

### 合成配方示例

例如用「余烬提灯」和萤石粉合成更亮的「星火提灯」：

```json
{
  "type": "minecraft:crafting_shapeless",
  "ingredients": [
    "#myrpg:ember_lantern",
    "minecraft:glowstone_dust"
  ],
  "result": {
    "id": "#myrpg:star_lantern",
    "count": 1
  }
}
```

玩家必须把真正的自定义物品「余烬提灯」（而非普通原版灯笼）放入工作台才能合成出带完整组件和模型的「星火提灯」。

### 战利品表示例

在宝箱或实体战利品表中直接把 `name` 写成 `"#myrpg:ember_lantern"`：

```json
{
  "pools": [
    {
      "rolls": 1,
      "entries": [
        {
          "type": "minecraft:item",
          "name": "#myrpg:ember_lantern"
        }
      ]
    }
  ]
}
```

::: details 原理说明：`#<物品ID>` 是如何生效的？
Minecraft 原版并不认识 `#<自定义物品ID>` 语法。当你通过 VS Code 的 `storyteller.watch`（或手动运行 `stc build`）构建数据包时，`stc` 的 `itemrewrite` 管线会在输出文件中自动把它展开：
- 原料展开为带 `fabric:custom_data` 校验的对象（匹配 `storyteller:item` 标记，防止普通原版物品浑水摸鱼）；
- 产物和战利品展开为底层 `base` 物品并合并完整组件与 `minecraft:set_components`。

源文件本身保持简洁；但如果你绕过 `stc` 直接把源文件复制到 `datapacks/`，这类引用不会展开。完整改写与校验规则见[自定义物品参考](/reference/items#配方与战利品表改写-stc-build-itemrewrite-pass)。
:::

下一章我们回到 NPC 的高阶演出能力：**GeckoLib 3D 模型、动画时间轴事件与技能状态机**。
