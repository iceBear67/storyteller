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
| `storyteller:consume` | 吃或喝完成 |

六个组件的值都是同一个对象：

```json
{
  "commands": "say used; st goto quest:start",
  "cancel": true
}
```

- `commands`：必填，字符串。按分号拆分，`\;` 表示字面分号，空字符串表示不运行命令。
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

命令以执行玩家为来源、管理员权限、`@s` 选择器运行，与触发实体一致：`;` 分隔多条命令，`\;` 是字面分号，裸写的 `st`/`state` 命令自动补前缀。目标实体与方块位置不会自动传给命令；需要时在命令里使用原版选择器与 `execute`。

`use` 在开始使用物品时触发；`consume` 在使用完成时触发。吃一个食物会先触发 `use`，吃完后再触发 `consume`。一次右键可能先触发 `use_on_block`，随后触发 `use`，取决于原版的路由；只需要一种时只写对应组件。

`attack_block` 在生存模式下每次开始破坏方块触发一次；创造模式按住左键时客户端会重复发送开始破坏，命令也会重复运行。

`consume` 的 `cancel` 为 `true` 时，物品不会被消耗，食物或药水效果也不会应用。

## 加载与报错

- 加载阶段检查 JSON 结构、`base` 是否存在、`base` 是否为 `minecraft:air`、component 键是否存在、component 是否可持久化，以及 ID 是否重复。
- component 的值可能引用动态注册表，例如附魔与伤害类型。数据包重载阶段没有注册表上下文，值在 `/st give` 时用服务端注册表解码；值不合法时命令直接失败并带上物品 ID。
- 定义重载只影响之后给出的物品。已经存在的物品保留给出时的 component。

## 资源包

`model` 是物品模型 ID。客户端资源包需要提供：

- `assets/<命名空间>/items/<路径>.json`：物品模型定义；
- 该定义引用的模型与纹理。

客户端需要安装模组，因为 `storyteller:custom_item` 是模组注册的物品类型。

## 获取物品

```text
/st give <目标> <物品> [数量]
```

```text
/st give @s mypack:elder_staff
/st give @a mypack:elder_staff 3
```

命令需要管理员权限。`目标` 使用原版实体选择器，命令来源可以是控制台；数量默认 1，按物品的最大堆叠数拆分，放不下的部分掉落在玩家附近。物品 ID 支持补全。
