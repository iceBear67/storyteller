# 触发实体

Storyteller 提供三种无外观的触发实体，均通过 `/summon` 配合 NBT 生成。

## 共同行为

- **执行环境**：通过 `CommandExecutor.run(player, "@s", command)` 以触发玩家为执行者、管理员权限（等级 2）执行命令序列。
- **裸名补前缀**：自动为 `expect`/`check`/`goto`/`return`/`try` 补 `st `，为 `set`/`get`/`del`/`add`/`sub`/`size` 补 `state `。
- **不支持 `wait`**：触发实体不经过对话脚本 `WaitActionPass`，写 `wait` 会报未知命令；`return` 也不会截断同一命令字符串中的后续命令。
- **缺省 NBT**：所有字段均可省略（坐标默认 `0.0`，空命令字符串不执行）。
- **物理与免疫**：无重力、免疫流体/活塞/传送门/火焰及一切伤害，只能通过 `/kill` 移除；旁观模式玩家不会触发任何事件。

## 三种实体详解

### 1. `storyteller:collision_trigger`（区域触发器）

| NBT 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `x1`, `y1`, `z1` | `double` | `0.0` | 相对实体位置的第一个角点偏移 |
| `x2`, `y2`, `z2` | `double` | `0.0` | 相对实体位置的第二个角点偏移（与角点 1 顺序任意） |
| `enter` | `string` | `""` | 玩家进入区域时执行的命令序列 |
| `leave` | `string` | `""` | 玩家离开区域时执行的命令序列 |

- **检测机制**：每游戏刻检测玩家包围盒（AABB）是否与两角点围成的包围盒相交（全省略时退化为实体所在的单点）。
- **内存集合边界**：记录「当前处于区域内的玩家」的集合**仅保存在内存中**：
  - 实体刚生成、区块重载、服务器重启、玩家断线重连、玩家从旁观模式切回非旁观模式且仍在区域内时，都会再次触发 `enter`；
  - 玩家在区域内断线或切入旁观模式时，**不会**触发 `leave`。
- **调试线框颜色**：红色。

### 2. `storyteller:interact_trigger`（交互触发器）

| NBT 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `runInteract` | `string` | `""` | 玩家右键交互时执行的命令序列 |
| `runAttack` | `string` | `""` | 玩家左键攻击时执行的命令序列 |

- **碰撞与距离**：固定 1×1 碰撞盒，始终可被准星命中，触发后会阻止原版交互/攻击处理。交互距离上限为 `entity_interaction_range + 3`（生存默认 6 格，创造默认 8 格）。
- **调试线框颜色**：绿色。

### 3. `storyteller:block_trigger`（方块触发器）

| NBT 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `runPlace` | `string` | `""` | 在实体所在方块位置放置方块时执行的命令序列 |
| `runBreak` | `string` | `""` | 破坏实体所在方块时执行的命令序列 |
| `cancel` | `string` | `"never"` | 取消策略，可选 `"never"`、`"always"`、`"onFailure"`、`"onSuccess"` |

- **监听位置**：`blockPosition()` 所在的单个方块坐标。
- **取消策略（`cancel`）**：缺省或空字符串视为 `"never"`，传入其他未定义字符串会在读取 NBT 时报错（[BlockCancelStrategy.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/entity/BlockCancelStrategy.kt)）。
  - `never`：永不取消，在方块破坏或放置完成后执行对应命令。
  - `always`：在方块破坏或放置之前执行对应命令（若非空），随后始终取消该次破坏或放置（对应命令为空时同样取消）。
  - `onFailure`：对应命令非空时在破坏或放置之前执行，当命令调用未成功（例如被 `check` 截断、原版命令执行失败或语法错误）时取消该次破坏或放置；对应命令为空时不取消。
  - `onSuccess`：对应命令非空时在破坏或放置之前执行，当命令调用成功时取消该次破坏或放置；对应命令为空时不取消。
- **触发时机与同步**：
  - 破坏通过 `PlayerBlockBreakEvents.BEFORE`（`cancel` 非 `never`）与 `PlayerBlockBreakEvents.AFTER`（`cancel` 为 `never`）触发；取消破坏时不移除方块、不掉落物品也不消耗工具耐久。
  - 放置通过 [BlockItemPlaceMixin.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/mixin/BlockItemPlaceMixin.kt) 在 `BlockItem.place` 校验可放置性之后触发（潜行放置同样生效）；取消放置时不写入方块、不消耗手持物品，并向客户端重新同步目标方块与物品栏。
- **调试线框颜色**：蓝色。

## 调试棒交互

手持原版**调试棒（`minecraft:debug_stick`）**右键或左键点击触发实体时，会在聊天栏打印其全部 NBT 属性且**不触发**绑定命令：

- `interact_trigger` 以及 `block_trigger` 所在的方块，在 `/st debug` 关闭时也可用调试棒查看（潜行对 `block_trigger` 所在方块使用调试棒则会执行原版切换方块状态）。
- `collision_trigger` 与 `block_trigger` 的实体本体需要开启 `/st debug` 后才能被准星选中并用调试棒查看。
