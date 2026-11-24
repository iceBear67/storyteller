# 命令与权限

## 权限矩阵

在对话脚本、触发实体与自定义物品交互组件中运行时，所有命令统一拥有**管理员权限（等级 2）**。在游戏聊天栏直接执行时的权限要求如下：

| 权限等级 | 命令 |
| --- | --- |
| 管理员（等级 2） | `/st expect`、`/st goto`、`/st check`、`/st try`、`/st run`、`/st give`、`/st debug`（全部子命令）、`/st reset player`、`/st reset global`、`/st reset all`、`/state set`、`/state del`、`/state add`、`/state sub` |
| 所有玩家（等级 0） | `/st return`、`/st reset`（无参数）、`/st run_action`、`/state get`、`/state size` |

## `/st` 流程与工具命令

| 命令 | 语法 | 说明 |
| --- | --- | --- |
| `expect` | `/st expect [对话引用...]` | 替换当前 frame 的允许跳转集合；不传参数则取消限制。要求玩家有进行中对话且每个引用存在。 |
| `check` | `/st check <表达式>` | 以 `Boolean(expr)` 求值；假值或异常均以标准命令失败结束（在命令序列中会终止后续命令）。 |
| `goto` | `/st goto <对话引用>` | 压入目标对话 frame；当前无活动对话时必须写全 `脚本ID:对话名称`。 |
| `return` | `/st return [all]` | 弹出当前顶层 frame；加 `all` 清空全部 frame 与点击允许集合。 |
| `reset` | `/st reset [player [<玩家选择器>]\|global\|all]` | 无参数时仅清空执行者的 frame 列表、挂起标记与点击允许集合并写入当前脚本校验和（保留普通状态键）；`player` 清空目标玩家（默认执行者）的全部玩家状态、对话状态与令牌记录；`global` 清空全局状态；`all` 清空全局状态、所有玩家状态（含离线玩家存档）与全部玩家令牌记录。 |
| `try` | `/st try <命令>` | 同步执行任意命令（支持 `st`/`state` 裸名补前缀），屏蔽其解析错误、运行期失败与红字错误反馈并固定返回成功；成功时的正常输出保留。 |
| `run_action` | `/st run_action <token>` | 客户端点击对白文本时的内部执行入口。 |
| `run` | `/st run <ns>:<fn> [<NBT>]` | 同步运行数据包 JS 脚本函数，详见[脚本函数](/reference/script-functions)。 |
| `give` | `/st give <玩家选择器> <物品ID> [数量]` | 发放自定义物品，详见[自定义物品](/reference/items)。 |
| `debug` | `/st debug [suspend\|trace\|dump [global\|frame]]` | 调试开关与诊断工具，见下文。 |

## `/state` 状态命令

所有状态命令默认作用于当前执行者的**玩家状态**；在命令后紧跟关键字 `global` 则读写**全局状态**。

- **读取回退**：不带 `global` 的 `get`、`size` 优先查找玩家状态，找不到时回退查找全局状态；写入与删除（`set`、`del`、`add`、`sub`）仅写入玩家状态。
- **`frame` 分支**：`set` 与 `get` 额外支持 `frame` 分支（目前仅支持 `intervalTicks`，必须为 `>= 0` 的整数；访问其他键报 `Unknown dialog frame key`；无进行中对话时命令失败）。
- **保留键与禁用名**：
  - `dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 禁止任何读写（直接报错）。
  - 玩家状态键名不能为 `global`（全部状态命令）或 `frame`（`set`/`get`）；全局状态可以使用这些名称（例如 `state set global frame 1`）。

### 值解析规则（`set`、`add`、`sub`）

命令取键名之后的全部剩余文本（可包含空格），按以下顺序解析：

1. 若首尾为成对单引号 `'...'` 或双引号 `"..."`，去掉外层引号；
2. `true` / `false` → `Boolean`；
3. 整数 → `Int`（超出 32 位范围则升格为 `Long`）；
4. 小数或科学计数法 → `Double`；
5. 非法或超范围数字直接报错，其余文本按 `String` 存储。

### 各子命令行为

| 命令 | 语法 | 行为与边界 |
| --- | --- | --- |
| `set` | `/state set [global\|frame] <键> <值>` | 写入或覆盖键值。 |
| `get` | `/state get [global\|frame] <键>` | 向命令来源输出当前值；键不存在则命令失败。 |
| `del` | `/state del [global] <键>` | 删除指定键；键不存在时静默忽略。 |
| `add` | `/state add [global] <键> <值>` | 目标为数字时相加；目标为列表时追加到末尾；键不存在时创建包含该元素的单元素列表；其他类型失败。 |
| `sub` | `/state sub [global] <键> <值>` | 目标为数字时相减；目标为列表时删除首个相等元素（无匹配则失败）；键不存在或其他类型失败。 |
| `size` | `/state size [global] <键>` | 输出并作为命令结果返回列表长度；键不存在或非列表时失败。 |

#### 数值运算与全局回退细节

- **整数运算**：先按 `Long` 计算（溢出 `Long` 失败）；若原值为 `Byte`/`Short`/`Int` 且操作数为 `Int`、结果仍在 `Int` 范围内，则写回 `Int`，否则写回 `Long`。
- **浮点运算**：任一侧为小数则按 `Double` 计算；数字与非数字运算失败。
- **全局值回退写回**：对「玩家状态不存在、但全局状态存在」的键执行不带 `global` 的 `add`/`sub` 时，会读取全局值参与运算，并将结果写入**玩家状态**（此后该玩家不再随全局值变化）。

## `/st debug` 调试命令

### 全局调试开关：`/st debug`

不带子命令时切换全局调试开关（可由服务器控制台执行；不写入存档，停服重置为关闭；变更实时通过 [DebugStatePayload.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/net/DebugStatePayload.kt) 同步到所有客户端）。开启后生效 4 项行为：

1. **聊天栏源码回显**（[DebugActionRenderer.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/runner/DebugActionRenderer.kt)）：对白仅在含条件、点击命令、颜色代码或内联命令时附加灰色源码行（发给同批观众）；命令与等待动作始终附加；条件为假被跳过的动作不显示。
2. **客户端线框**（[TriggerDebugRenderer.kt](https://github.com/iceBear67/storyteller/blob/master/src/client/kotlin/io/ib67/mods/storyteller/client/TriggerDebugRenderer.kt)）：
   - `collision_trigger`：红色区域线框
   - `interact_trigger`：绿色碰撞盒线框
   - `block_trigger`：蓝色方块线框
   - `storyteller:character`：黄色包围盒 + 队伍色轮廓（无队伍为白色）
3. **异常广播**：动作条件、`st_predicate`、`check` 求值抛异常时广播给全体在线玩家（`check` 正常求值为假仅通知执行者）。
4. **世界发现广播**：若 `config/storyteller.json` 中 `announceWorld` 为 `true`，开启 UDP 组播。

### 诊断子命令（不受全局调试开关限制）

| 子命令 | 允许来源 | 输出说明 |
| --- | --- | --- |
| `/st debug suspend` | 仅玩家 | 切换执行者的 `dialogSuspended` 标记。 |
| `/st debug trace` | 仅玩家 | 从栈底到栈顶打印全部 frame：`#0 脚本:对话 action=下标 ticks=刻数`（动作开始前 `ticks=null`；无 frame 时输出灰色 `No dialog frames`）。 |
| `/st debug dump` | 仅玩家 | 按字母序打印玩家状态（每行超 50 字符换行，白键灰值，空时输出 `(empty)`；隐藏 3 个内部键；有活动对话时附带 6 个派生 frame 变量）。 |
| `/st debug dump global` | 玩家/控制台 | 按相同格式打印全局状态。 |
| `/st debug dump frame` | 仅玩家 | 打印 `suspended` 状态以及顶层 frame 的全部字段（含 `allowedContinuation` 与 `poppedCommands`；无对话时输出 `No active dialog frame`）。 |
