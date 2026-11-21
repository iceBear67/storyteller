# 自定义物品

自定义物品由数据包定义。服务端在给出物品时把模型、名称与 component 写进 `ItemStack`，客户端安装模组与对应资源包后即可显示。物品通过 `/st give` 获得。

## 文件位置

定义放在 `data/<命名空间>/item/` 下，允许子目录，扩展名 `.json`。ID 保留命名空间，例如 `data/mypack/item/elder_staff.json` 的 ID 是 `mypack:elder_staff`。注册表监听 ID 为 `storyteller:item_specs`。

## 字段

| 字段 | 类型 | 含义 |
| --- | --- | --- |
| `base` | 字符串 | 必填，已注册的非空气物品 ID，用来继承默认 component |
| `model` | 字符串 | 必填，物品模型 ID，对应资源包里的 `assets/<命名空间>/items/<路径>.json` |
| `components` | 对象 | 可选，要叠加或删除的 component |

```json
{
  "base": "minecraft:iron_sword",
  "model": "mypack:elder_staff",
  "components": {
    "minecraft:item_name": {"text": "Elder Staff", "color": "gold"},
    "minecraft:rarity": "epic",
    "minecraft:lore": [{"text": "A staff of the elder.", "color": "gray"}],
    "minecraft:custom_data": {"quest": "elder"}
  }
}
```

## components

`components` 直接交给 `DataComponentPatch.CODEC` 解析，格式与原版战利品表的 `minecraft:set_components` 函数一致。键是 component ID，值是该 component 在 JSON 里的表示。

叠加顺序：

1. 复制 `base` 的 component；
2. 叠加 `components` 里的新增与覆盖项；
3. 用 `model` 写入 `item_model`；
4. 在 `custom_data` 的 `storyteller:item` 键写入定义 ID。

删除从 `base` 继承的 component 时，键前加 `!`，值写 `{}`：

```json
{
  "base": "minecraft:iron_sword",
  "model": "mypack:plain_staff",
  "components": {
    "!minecraft:max_damage": {},
    "minecraft:max_stack_size": 3
  }
}
```

`minecraft:item_model` 不能写在 `components` 里，模型只由 `model` 字段决定。物品定义里不允许出现 `base`、`model`、`components` 之外的字段。

`base` 的默认 component 会一起复制。用 `minecraft:iron_sword` 作 `base` 时物品自带耐久与攻击属性；在 `minecraft:paper` 上添加 `max_damage` 时，需要同时把 `max_stack_size` 设为 1，否则物品在给出时会被拒绝。

## 交互命令

模组注册六个组件，让物品在交互时运行命令：

| 组件 | 触发时机 |
| --- | --- |
| `storyteller:use` | 右键使用物品 |
| `storyteller:use_on_block` | 右键方块 |
| `storyteller:use_on_entity` | 右键实体 |
| `storyteller:attack_entity` | 左键攻击实体 |
| `storyteller:attack_block` | 左键开始破坏方块 |
| `storyteller:consume` | 物品使用完成，例如进食、饮用药水、使用山羊角或望远镜 |

六个组件的值都是同一个对象：

```json
{
  "commands": "say used; st goto quest:start",
  "cancel": true
}
```

- `commands`：必填，字符串。按分号拆分，`\;` 表示字面分号；在 JSON 文件里需要写成 `\\;`。空字符串表示不运行命令。
- `cancel`：可选，默认 `false`。`true` 时命令执行后阻止对应的原版交互；`false` 时继续原版交互。

完整定义示例：

```json
{
  "base": "minecraft:apple",
  "model": "mypack:quest_apple",
  "components": {
    "storyteller:use": {
      "commands": "say you reach for the apple",
      "cancel": false
    },
    "storyteller:consume": {
      "commands": "state add global apples 1; st goto quest:after_apple",
      "cancel": false
    }
  }
}
```

命令以执行玩家为来源、管理员权限、`@s` 选择器运行，与触发实体一致：`;` 分隔多条命令，`\;` 是字面分号（JSON 文件里写 `\\;`），裸写的 `st`/`state` 命令自动补前缀。目标实体与方块位置不会自动传给命令；需要时在命令里使用原版选择器与 `execute`。六个组件只为服务端玩家运行命令；旁观玩家和已断线的玩家不会触发。

`use` 在开始使用物品时触发；`consume` 在使用完成时触发。吃一个食物会先触发 `use`，吃完后再触发 `consume`。提前松开使用不会触发 `consume`；使用过程中把物品换成其他物品也不会触发。弩这类松开才生效的物品，正常操作不会等到使用计时结束。一次右键可能先触发 `use_on_block`，随后触发 `use`，取决于原版的路由；只需要一种时只写对应组件。

`attack_block` 在生存模式下每次开始破坏方块触发一次；创造模式按住左键时客户端会重复发送开始破坏，命令也会重复运行。

`consume` 的 `cancel` 为 `true` 时，物品不会被消耗，食物或药水效果也不会应用。

## 加载与报错

- 加载阶段检查 JSON 结构、`base` 是否存在、`base` 是否为 `minecraft:air`、component 键是否存在、component 是否可持久化，以及 ID 是否重复。
- component 的值可能引用动态注册表，例如附魔与伤害类型。物品定义加载时不解析 component 的值；第一次构造物品时才用服务端注册表解码。`/st give` 与 NPC 物品栏的 `customItem` 都会构造物品：组件值或组件组合不合法时，前者让命令失败，后者让 NPC 数据包重载失败，错误都带物品 ID。
- 定义重载只影响之后给出的物品。已经存在的物品保留给出时的 component。

## 资源包

`model` 是物品模型 ID。客户端资源包需要提供：

- `assets/<命名空间>/items/<路径>.json`：物品模型定义；
- 该定义引用的模型与纹理。

物品类型来自定义里的 `base`，客户端需要资源包提供模型。模组仍然需要安装在客户端，因为 `storyteller:use` 等自定义 component 由模组注册。

## 获取物品

```text
/st give <目标> <物品> [数量]
```

```text
/st give @s mypack:elder_staff
/st give @a mypack:elder_staff 3
```

命令需要管理员权限。`目标` 必须是玩家选择器或玩家名，例如 `@s`、`@a`、`@p[team=red]`；`@e` 这类选择器（包括 `@e[type=player]`）会被拒绝。命令来源可以是控制台。数量默认 1，对每个目标玩家分别发放，最小为 1，单次最多发放的数量为最大堆叠数的 100 倍，超过时命令报错并且不发放任何物品，提示为 `Too many items: maximum is <上限> for <物品名称>`。物品按最大堆叠数拆分，放不下的部分生成没有拾取延迟的掉落物，并且只能由该玩家拾取。物品 ID 支持补全。

## 物品配方

自定义物品可以作为配方产物、配方原料与战利品表条目。数据包里写成 `#<定义ID>`，由 `stc build` 的 `itemrewrite` pass 展开成游戏能读取的形式。绕过 stc 直接安装的数据包不会得到展开，游戏会把 `#` 开头的字符串当作物品标签或解析失败。

定义 `data/mypack/item/quest_note.json`：

```json
{
  "base": "minecraft:paper",
  "model": "mypack:quest_note",
  "components": {
    "minecraft:item_name": {"text": "Quest Note", "color": "gold"},
    "minecraft:rarity": "uncommon",
    "minecraft:custom_data": {"quest": "note"}
  }
}
```

### 作为配方产物

配方结果直接写定义引用：

```json
{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper", "minecraft:ink_sac"],
  "result": "#mypack:quest_note"
}
```

需要数量时写成对象：

```json
{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["minecraft:paper", "minecraft:ink_sac"],
  "result": {
    "id": "#mypack:quest_note",
    "count": 2
  }
}
```

构建后结果展开为 `base` 物品 ID 与完整组件：

```json
{
  "id": "minecraft:paper",
  "components": {
    "minecraft:item_model": "mypack:quest_note",
    "minecraft:item_name": {"text": "Quest Note", "color": "gold"},
    "minecraft:rarity": "uncommon",
    "minecraft:custom_data": {
      "quest": "note",
      "storyteller:item": "mypack:quest_note"
    }
  }
}
```

- 展开后的组件来自定义里的 `components`，加上 `model` 写入的 `item_model` 与 `custom_data` 里的 `storyteller:item` 标记。
- 结果对象可以自带 `components`，与定义里的 `components` 使用同一套校验；`!<ID>: {}` 可以删除定义里的组件，同名组件覆盖定义里的值，`minecraft:item_model` 不能写在结果组件里。
- `crafting_transmute` 与 `smithing_transform` 会先把输入物品的组件补丁应用到结果模板。定义没有删除的输入组件可能保留到结果，与 `/st give` 的组件不完全相同。
- `minecraft:brewing` 的 `output` 使用相同的展开规则。

### 作为配方原料

原料位置写 `#<定义ID>`：

```json
{
  "type": "minecraft:crafting_shaped",
  "pattern": [" C ", "CGC", " C "],
  "key": {
    "C": "#mypack:quest_note",
    "G": "minecraft:gold_ingot"
  },
  "result": {
    "id": "minecraft:gold_block"
  }
}
```

构建后改写为 Fabric 的自定义原料：

```json
{
  "fabric:type": "fabric:custom_data",
  "base": "minecraft:paper",
  "nbt": {"storyteller:item": "mypack:quest_note"}
}
```

这个原料按 `base` 与 `custom_data` 标记匹配，只接受该定义产出的物品。`#<其它 ID>` 没有对应定义时保留为原版物品标签。

一个原料的备选数组里出现定义引用时，整个数组改写为 `fabric:any`：

```json
{
  "fabric:type": "fabric:any",
  "ingredients": [
    {"fabric:type": "fabric:custom_data", "base": "minecraft:paper", "nbt": {"storyteller:item": "mypack:quest_note"}},
    "minecraft:paper"
  ]
}
```

`fabric:any`、`fabric:all`、`fabric:difference`、`fabric:components`、`fabric:custom_data` 里的原料字段同样会被展开。`minecraft:brewing` 的 `input`、`reagent` 通过其中的 `item` 字段引用定义。改写器按配方类型确定原料字段：`crafting_shaped` 的 `key`，`crafting_shapeless` 的 `ingredients`，`crafting_transmute` 的 `input` 与 `material`，`smelting`、`blasting`、`smoking`、`campfire_cooking`、`stonecutting` 的 `ingredient`，`smithing_transform` 与 `smithing_trim` 的 `template`、`base`、`addition`；其他配方类型尝试 `ingredient`、`template`、`base`、`addition`、`input`、`material`、`ingredients`、`key`。定义引用写在这些字段之外时不会被改写，构建会报错。

### 战利品表

物品条目写 `name`：

```json
{
  "type": "minecraft:item",
  "name": "#mypack:quest_note",
  "weight": 1
}
```

构建后在 `modifier` 最前面插入组件设置：

```json
{
  "type": "minecraft:item",
  "name": "minecraft:paper",
  "weight": 1,
  "modifier": [
    {
      "type": "minecraft:set_components",
      "components": {
        "minecraft:item_model": "mypack:quest_note",
        "minecraft:item_name": {"text": "Quest Note", "color": "gold"},
        "minecraft:rarity": "uncommon",
        "minecraft:custom_data": {
          "quest": "note",
          "storyteller:item": "mypack:quest_note"
        }
      }
    }
  ]
}
```

条目里的 `children` 数组按同样规则递归处理，嵌套在 `minecraft:alternatives` 等条目里的 `minecraft:item` 定义引用也会展开并插入 `minecraft:set_components`。

标签条目可以用 `items` 引用定义：

```json
{
  "type": "minecraft:tag",
  "items": "#mypack:quest_note",
  "expand": true
}
```

构建后转换为 `minecraft:item` 条目，删除 `items` 与 `expand`。`items` 是数组时不能包含定义引用，因为一个标签条目无法为其中一个元素单独附加组件。`minecraft:set_item` 的 `item` 也不接受定义引用。

### 报错与构建前提

- 配方产物、战利品表 `minecraft:item.name` 引用未知定义时构建失败，错误包含文件路径与字段位置。
- `stc build` 在改写配方与战利品表之前校验每个物品定义：根对象只允许 `base`、`model` 与 `components`；`base`、`model` 与 component ID 必须写成完整的 `命名空间:路径`；`base` 不能是 `minecraft:air`；component ID 不能是 `minecraft:item_model`；删除键的值必须是空对象 `{}`；同一个 component 不能同时设置与删除；`minecraft:custom_data` 必须是对象。任一条件不满足都会让构建失败，错误包含定义文件路径与字段位置；`base`、`model` 的格式错误提示为 `<文件>.<字段>: ... is not a valid identifier`，component ID 的格式错误提示为 `<文件>.components: ... is not a valid component ID`。物品定义 JSON 无法解析时同样让 `stc build` 失败，错误包含定义文件路径。
- 定义引用只能出现在本节列出的位置。`#<定义ID>` 出现在其他字段时构建失败，错误为 `item definition ... appears in an unsupported position`；`components`、`nbt`、`pattern` 下的字符串不参与这项检查。
- 原料与 `minecraft:tag.items` 的 `#<ID>` 没有对应定义时保留为原版标签。
- `#<定义ID>` 只在 `stc build`、`stc build --watch` 与 `stc build --world` 的输出里展开，工作区源文件保持不变。
- 物品定义 JSON 原样写入数据包，运行时仍由 `CustomItemRegistry` 读取。
- 与定义 ID 同名的原版物品标签会被当作定义引用，命名时避免与标签冲突。
