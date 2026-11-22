# 自定义物品

> **设计说明**：Storyteller 的自定义物品**不会**向 Minecraft 物品注册表注册新物品类型，而是对既有 `base` 物品的组件补丁、模型与标记的模板描述（`CustomItemSpec`），以便 `/st give`、NPC 物品栏（`customItem`）以及配方/战利品表（`#<定义ID>`）按统一 ID 复用。

## 物品定义：`data/<命名空间>/item/**/*.json`

- **重载监听器**：`storyteller:item_specs`（安装顺序早于 `storyteller:npc_specs`）。
- **物品 ID**：`<命名空间>:<相对 item/ 去掉 .json 的路径>`。
- **严格仅允许 3 个字段**：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `base` | `string` | **是** | 已注册的非 `minecraft:air` 原版物品 ID。 |
| `model` | `string` | **是** | 客户端物品模型 ID，对应资源包 `assets/<ns>/items/<路径>.json`。 |
| `components` | `object` | 否 | 原版 `DataComponentPatch.CODEC` 格式；删除继承组件写作 `"!<组件ID>": {}`。**禁止**在此写入 `minecraft:item_model`。 |

### 构造顺序与校验时机

`CustomItemSpec.createStack` 构造物品栈时的叠加顺序：

1. 复制 `base` 物品默认组件；
2. 叠加 `components` 补丁；
3. 写入 `minecraft:item_model`（取自 `model`）；
4. 写入 `minecraft:custom_data` 中的 `"storyteller:item": "<定义ID>"` 标记；
5. 执行 `ItemStack.validateStrict` 严格校验。

- **加载期校验**：JSON 结构、`base` 存在性、component ID 存在性与可持久化性、物品 ID 唯一性。
- **构造期校验**：依赖动态注册表的组件值与 `ItemStack.validateStrict` 在构造物品时执行（`/st give` 失败返回命令错误；NPC `inventory` 的 `customItem` 失败令 NPC 重载失败）。
- 数据包重载不会修改已经发放到世界或背包里的物品实例。

## 发放命令：`/st give`

```mcfunction
/st give <玩家选择器> <物品ID> [数量]
```

- **权限**：管理员（等级 2），可由控制台执行。
- **目标限制**：拒绝非玩家选择器（包含 `@e` 与 `@e[type=player]`，需使用 `@s`/`@p`/`@a`/`@r` 或玩家名）。
- **数量限制**：`1 .. 100 * maxStackSize`。超限直接报错 `Too many items: maximum is <上限> for <名称>` 且不发放任何物品。
- **溢出处理**：按最大堆叠数自动拆分；背包放不下的部分在玩家附近生成无拾取延迟、仅归属该玩家的掉落物。

## 六个交互组件

| 组件 ID | 触发时机 |
| --- | --- |
| `storyteller:use` | 玩家右键使用物品 |
| `storyteller:use_on_block` | 玩家手持物品右键点击方块 |
| `storyteller:use_on_entity` | 玩家手持物品右键点击实体 |
| `storyteller:attack_entity` | 玩家手持物品左键攻击实体 |
| `storyteller:attack_block` | 玩家手持物品左键开始破坏方块 |
| `storyteller:consume` | 玩家使用物品完成（如进食、饮药，由 Mixin 触发） |

### 组件值结构

```json
{
  "commands": "cmd1; cmd2",
  "cancel": false
}
```

- `commands`（必填）：命令序列，JSON 字符串内字面分号写成 `\\;`。
- `cancel`（可选，默认 `false`）：为 `true` 时阻止原版交互（`consume` 设为 `true` 时既不消耗物品也不生效）。

### 触发规则与边界

- 仅服务端在线的非旁观模式玩家可触发；命令以管理员权限、`@s` 执行，支持 `st`/`state` 裸名补前缀。
- 被点击的目标实体或方块坐标**不会**自动传入命令。
- **复合触发注意**：
  - 食用食物会先触发 `use`，读条完成后再触发 `consume`（中途松开或切换槽位不触发 `consume`）；
  - 一次右键点击方块可能先后触发 `use_on_block` 与 `use`；
  - 创造模式下按住左键对着方块会重复触发 `attack_block`。

---

## 配方与战利品表改写（`stc build` `itemrewrite` Pass）

在数据包配方与战利品表中可以使用 `#<定义ID>` 引用自定义物品。该语法**仅在 `stc build`（含 `--watch` / `--world`）输出时展开**（源文件本身不变；直接将源文件放入 `datapacks/` 不会展开）。

> 注意：若原版物品标签与某个自定义物品定义 ID 同名，改写时会优先按自定义物品处理。

### 配方改写规则

- **配方产物**（`result` 以及 `minecraft:brewing` 的 `output`）：
  - 支持简写 `"#id"` 或对象 `{"id": "#id", "count": n, "components"?: ...}`；
  - 展开为 `base` + 合并组件（产物中的 `components` 可覆盖定义组件，或用 `"!id": {}` 删除定义组件，禁止写 `minecraft:item_model`）。
  - 注意：`crafting_transmute` 与 `smithing_transform` 可能保留未被显式删除的输入物品组件。
- **配方原料**：
  - 单个 `"#id"` 展开为：
    ```json
    {"fabric:type": "fabric:custom_data", "base": "<base>", "nbt": {"storyteller:item": "<id>"}}
    ```
  - 备选数组中含 `#id` 时改写为 `fabric:any`；
  - 递归支持 `fabric:any`、`fabric:all`、`fabric:difference`、`fabric:components`、`fabric:custom_data` 以及 `minecraft:brewing` 的 `input`、`reagent.item`；
  - 按配方类型检查已知原料字段；未定义物品的 `#id` 保留为原版物品标签。

### 战利品表改写规则

- `minecraft:item` 条目的 `name: "#id"` → 替换为 `base`，并在 `modifier` 开头插入 `minecraft:set_components`（递归处理 `children`）。
- `minecraft:tag` 条目的 `items: "#id"` → 转换为 `minecraft:item` 并删除 `items` 与 `expand`。
- **限制**：`items` 为数组时禁止包含自定义物品引用；`minecraft:set_item.item` 不支持 `#id`。

### 构建期校验

`stc build` 在改写前严格校验全部物品定义：

- `base`、`model` 与所有 component ID 必须为完整 `命名空间:路径`；
- `base` 不能为 `minecraft:air`；
- 禁止在 `components` 中写 `minecraft:item_model`；
- 删除组件的值必须为 `{}`，且禁止同一组件既设置又删除；
- `minecraft:custom_data` 的值必须为 JSON 对象；
- 自定义物品引用出现在不支持位置时报错 `item definition ... appears in an unsupported position`（`components`、`nbt`、`pattern` 内部不做此检查）。
