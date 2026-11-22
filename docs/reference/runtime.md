# 对话运行机制

## Frame 栈模型

每名玩家在 `PlayerState` 中维护一个 `DialogFrame` 列表（栈结构），每个 frame 包含以下字段：

| 字段 | 说明 |
| --- | --- |
| `scriptId` | 所属脚本 ID |
| `dialogId` | 所属对话名称 |
| `actionIndex` | 当前正在执行或即将执行的动作下标 |
| `actionTicks` | 当前动作已运行的刻数（动作开始前为 `null`） |
| `intervalTicks` | 动作间等待刻数（压入时取全局 `dialogIntervalTicks`，默认 `1`） |
| `nextActionTick` | 允许开始下一动作的服务器刻 |
| `allowedContinuation` | 由 `expect` 设置的合法跳转目标集合（仅约束当前层） |
| `poppedCommands` | 本层已向玩家弹出过的点击命令 token 集合 |

### 推进与压栈/弹栈规则

- `DialogSessionRunner` 每个服务器游戏刻**只推进顶层 frame**（玩家离线或 `dialogSuspended == true` 时跳过）。
- **`goto`**：压入新 frame 到栈顶，原顶层暂停。
  - 若 `goto` 位于独立命令动作序列的中途，子对话弹出后会继续执行该序列在 `goto` 之后的剩余命令，再进入下一动作；
  - 若 `goto` 位于点击命令序列中，整条点击序列在同刻立即执行完毕，子对话弹出后下层从原暂停动作与进度继续。
- **自动弹栈**：顶层 frame 的所有动作耗尽后，在下一个游戏刻自动弹出并恢复下层 frame。
- **`return`**：立即弹出顶层 frame；`return all` 清空全部 frame 并清空点击允许集合。
- **`expect`**：替换当前 frame 的 `allowedContinuation`。非空时，`goto` 目标不在集合内会报错 `Dialog is not allowed by the current frame`；传入空参数可取消限制。

## 动作推进与显示时长

当一个动作完成时，设置 `nextActionTick = currentTick + intervalTicks`。由于每刻最多推进 1 个动作，`intervalTicks` 为 `0` 与 `1` 的实际推进速度相同。

动作开始执行时（`ticksSinceAction == 0`），按类型分别处理：

### 对白动作

1. **条件求值**：在动作开始时求值一次条件；为 `false` 则跳过本动作。
2. **NPC 演出**（`playCharacterSpeech`）：以玩家包围盒向各方向外扩 32 格，查找纯文本名与说话人匹配的最近 `storyteller:character`，令其转向玩家、挥动主手并播放其 `voice` 声音事件。
3. **渲染与发送**（`renderDialogue`）：渲染正文（执行内联命令、应用样式与 NPC 名称替换）并发送给观众选择器匹配的玩家（未显式指定时使用 `defaultAudienceSelector`）。
4. **等待时长**：
   `durationTicks = min(200, 20 + 人物名称长度（含 ": "）+ 字面正文长度)`
   - 颜色代码、内联命令源码与内联命令输出结果均**不计入**字数；
   - 旁白无人物名称，只计字面正文长度。

### 命令动作

1. 动作开始时求值一次条件；为 `false` 则跳过。
2. 通过后，**每个游戏刻执行 1 条命令**。
3. 若某条命令未成功（包括 `check` 求值为假、原版命令执行失败、解析语法错误、选择器匹配为空或异常，或抛出运行时异常），立即终止本动作的剩余命令并按完成推进到下一动作。需要允许某条命令失败并继续执行后续命令时，使用 `try <命令>` 包裹。

### `wait` 动作

1. 动作开始时求值一次条件；为 `false` 则跳过。
2. `wait <N>` 等待 `N` 个游戏刻；无参数的 `wait` 永久等待直至被外部 `goto`、`return` 或 `/st reset` 改变栈状态。

## 点击 Token 生命周期

客户端点击对白时发送 `/st run_action <token>`，在**同一游戏刻**内顺序执行整条命令序列（无逐刻间隔，不支持 `wait`）。

### 允许集合（仅存内存，不写入存档）

- 对白动作开始时，点击命令 token 记入当前 frame 的 `poppedCommands` 并加入执行者的允许集合；文本发送时，所有观众也会将该 token 加入各自的允许集合。
- **压入新对话**：替换玩家的允许集合（新对话初始为空）。
- **弹出对话**：恢复下层 frame 的允许集合。
- **弹出最后一层**：保留结束对话的允许集合（使结尾选项在无需 `wait` 的情况下仍可点击）。
- **观众视角**：观众收到他人对话里的点击 token 后，会一直保留到该观众自己压入或弹出对话为止。
- **`return all` 与 `/st reset`**：清空允许集合。
- **重启与断线**：服务器重启后即使脚本校验和不变，内存中的允许集合已为空，点击旧聊天记录会报 `Unknown action token`；同一服务器进程内断线重连不清空。

### 消耗与失效规则

- 默认每名玩家对同一 token 仅可使用 1 次，再次点击报 `Action token was already used`；带 `repeatable` 修饰符的 token 不限次数。
- 已用记录在命令执行**之前**写入，命令执行失败不会退回；当该对白再次发送给接收者时，清除这些接收者对该 token 的已用记录。
- 数据包重载会清空全局 token 表与已用记录；若脚本校验和变化，同时清空所有玩家的允许集合。修改点击命令内容会生成新 token，旧聊天记录中的 token 报 `Unknown action token`。
- 独立命令动作也会注册 token，但由会话运行器直接查表执行，不经 `/st run_action`，也不消耗已用记录。

## 条件异常与挂起机制

- **动作行条件抛异常**（捕获为 `ConditionEvaluationException`）：
  1. 设置 `PlayerState.dialogSuspended = true`（写入玩家存档，跨断线与重启保留）；
  2. 停止推进该玩家的对话会话，记录服务端日志；
  3. 若全局调试模式开启，将错误信息广播给全部在线玩家。
  - 挂起期间玩家仍可点击已有对白按钮（`/st run_action` 不检查挂起）。
  - 解除挂起的三种方式：`/st debug suspend`、`/st reset`，或修改脚本内容使校验和变化后 `/reload`。恢复后从当前动作开头重新求值。
- **`check` 表达式抛异常**：
  - 记录日志，调试模式下广播 `Check expression failed: <expr> (<reason>)`，通知执行者，终止当前命令序列剩余命令，对话继续下一动作，**不会挂起玩家**。
