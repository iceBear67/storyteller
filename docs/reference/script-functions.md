# 脚本函数

## 文件位置与模块规范

- **重载监听器**：`storyteller:script_functions`（安装顺序早于 `storyteller:settings_load`）。
- **路径**：`data/<命名空间>/scripts/**/*.mjs`
- **函数 ID**：`<命名空间>:<导出名>`。子目录路径**不参与**函数 ID；同一命名空间内不同文件导出同名函数会导致重载失败。
- **语法约束**：
  - 所有导出必须可调用（`export function`、`export const/let` 箭头函数或函数表达式）。
  - **禁止** `export default`、非函数导出、无导出、以及任何 `import` 语句。
- **顶层代码执行生命周期**：
  1. 数据包加载期在临时上下文中执行一次以发现导出（随后丢弃该上下文）。
  2. 首次运行时在运行时上下文中再执行一次；此后同一模块内的函数共享顶层变量，直至下次重载成功。
  3. 顶层代码无法访问 `player`、`global`、`view`、`param`、`ctx`。

## 调用方式与返回值

```mcfunction
/st run <命名空间>:<函数名> [<NBT复合标签>]
```

- **权限**：管理员（等级 2），在脚本/触发实体/物品交互中可用。
- **同步执行**：必须同步返回，可配合原版 `execute store result` 捕获整型返回值。
- **返回值映射**：

| JS 返回值 | 命令结果 |
| --- | --- |
| `null` / `undefined` / 无返回 | 成功，返回 `1` |
| `true` | 成功，返回 `1` |
| `false` | 成功，返回 `0` |
| 32 位有符号整数范围内的整数 | 成功，返回该整数 |
| 小数、超 32 位范围的数、字符串、对象、`Promise` | **命令失败** |

## 函数参数

函数接收单个只读解构对象 `{ player, global, view, param, ctx }`：

### `player`

- 可读写的当前玩家自有状态（**不回退**全局状态），并附带 6 个只读 Frame 派生变量（`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick`）。
- 当命令来源不是玩家（如控制台或非玩家实体）时，`player` 为 `null`。
- 嵌套对象与数组可原地修改并写回存档。
- 读写 3 个内部保留键（`dialogStack`、`dialogScriptChecksum`、`dialogSuspended`）或写入 Frame 变量会抛出异常。

### `global`

- 可读写的全局状态对象；嵌套对象与数组同样支持原地修改并写回存档。

### `view`

- 只读合并视图（玩家状态优先于全局状态），包含 6 个 Frame 派生变量与 `view.global`。
- 实时反映同一函数内对 `player` / `global` 的写入。
- 任意层级均禁止写入；3 个内部键在顶层隐藏（但在 `view.global` 中可读）。

### `param`

- 调用 `/st run` 时传入的 NBT 复合标签的只读视图（未传入时为空对象）。

### `ctx`

只读上下文对象，包含以下字段：

| 字段 | 说明 |
| --- | --- |
| `source` | 原版 `CommandSourceStack` |
| `player` | 当前 `ServerPlayer`（非玩家来源为 `null`） |
| `server` | 当前 `MinecraftServer` |
| `scriptId` | 当前执行的脚本函数 ID |
| `frame` | 顶层 `DialogFrame` 视图（无活动对话时为 `null`），包含 `scriptId`、`dialogId`、`actionIndex`、`actionTicks`（动作开始前/首刻/动作间隔期间为 `null`）、`intervalTicks`（**唯一可写字段**，必须为 `>= 0` 的整数，写入会标记 dirty 并在下个动作完成时生效）、`nextActionTick` |

## 类型转换与运行限制

- **允许写入状态的值**：
  - `boolean`、`string`
  - 有限 `number`（按 `Int` → `Long` → `Double` 自动选型）
  - 数组（元素禁止为 `null` / `undefined`）
  - 普通对象（值为 `null` / `undefined` 的成员会被跳过；`Date` 会被序列化为空对象 `{}`）
- **拒绝写入的值**：非有限数（`NaN`、`Infinity`）、函数、Java 宿主对象；最大嵌套深度为 `64`。
- **删除键**：对属性赋 `null` / `undefined` 或使用 `delete` 会删除该键（删除不存在的键不报错且不标 dirty）。
- **读取精度**：从状态读取数字进入 JS 时统一为 JS `number`（不区分原整数/浮点类型，超过 `2^53` 的 `Long` 会损失精度）。
- **隔离与安全**：
  - 所有脚本函数共用同一个 `globalThis`（数据包重载不清空，停服清空）。
  - `player`、`global`、`view` 仅在本次调用期间有效，函数返回后再次读取会失败，**切勿将其缓存到 `globalThis`**。
  - **无执行超时限制**：死循环会直接阻塞 Minecraft 主线程。
