# 调试与排错

对话跑得不对时，模组提供一套调试命令查看脚本、状态与进度。这一章介绍这些命令的用法与常见问题的排查方法。本章的调试命令需要游戏管理员权限（权限等级 2）；`/st reset` 没有权限要求，所有玩家都可以执行。

## 打开调试

```text
/st debug
```

全局调试开关，再次执行关闭。调试状态不会保存，服务器启动与停止时重置为关闭；切换时服务器把状态同步给全部在线玩家，玩家加入时也会收到当前状态。开启后：

- 对白显示时附加一行灰色的调试信息，内容是动作的脚本写法：条件表达式、说话人、文本、颜色代码、内联命令、观众选择器，以及点击命令对应的命令文本；带条件、点击命令、颜色代码或内联命令的对白才附加，命令动作与等待动作始终附加。条件为假的动作会被跳过，不显示调试文本，也不执行；点击命令的 token 在 `/st debug dump frame` 的 `poppedCommands` 里查看；
- 触发实体与角色画出线框：碰撞区域红色、交互实体绿色、方块位置蓝色、角色黄色，角色轮廓按队伍颜色绘制，没有队伍或队伍没有颜色时为白色。手持调试棒点击 `interact_trigger` 或含 `block_trigger` 的方块可以查看属性，调试关闭时也能用；`collision_trigger` 与 `block_trigger` 实体需要开启调试才能被选中，见[触发实体](./triggers.md)；
- 动作条件求值出错时向全部在线玩家广播错误信息；`st_predicate` 选择器谓词求值出错与 `/st check` 表达式求值出错时同样广播，谓词按每个候选玩家各广播一条；`/st check` 结果为假时只通知执行玩家；
- 全局配置 `announceWorld`（`config/storyteller.json`）为 `true`（默认 `false`）时，开启调试后发送一次世界信息，之后每 21 游戏刻通过 UDP 向 `239.255.67.83:25585` 发送一条 JSON 消息，包含 `type`（值为 `storyteller.world`）、`worldName`、`worldPath` 与 `gameVersion`；配置在启动时读取，修改后需要重启。字段说明见[配置](../reference/configuration.md)。

## 查看状态

这些子命令不读取调试开关，调试关闭时照常工作。`dump`、`dump frame`、`trace` 与 `suspend` 需要玩家执行，`dump global` 可以在控制台执行；`/st debug` 本身可以在控制台切换。

```text
/st debug dump
```

打印执行玩家自己的玩家状态，条目按字母顺序排列、用空格分隔，当前行超过 50 个字符时换行，单个条目超过 50 个字符时不再拆分；键为白色，值为灰色，没有条目时输出灰色的 `(empty)`。输出会隐藏 `dialogStack`、`dialogScriptChecksum` 与 `dialogSuspended`；存在进行中的对话时，还会带上 `currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks` 与 `sessionNextActionTick`，这些值由当前 frame 派生，不属于存档键，`actionTicks` 只在动作开始后出现。`dump global` 打印全局状态，`dump frame` 打印当前对话 frame 的全部字段与执行玩家的挂起标记：

| 字段 | 含义 |
| --- | --- |
| `suspended` | 执行玩家的挂起标记，不属于 frame |
| `scriptId` / `dialogId` | 当前脚本与对话 |
| `actionIndex` / `actionTicks` | 当前动作下标与已进行游戏刻，动作开始前 `actionTicks` 为 `null` |
| `intervalTicks` / `nextActionTick` | 动作间隔与下一个动作允许开始的时间 |
| `allowedContinuation` | `expect` 设置的允许列表 |
| `poppedCommands` | 已展示过的点击 token |

没有进行中的对话时，`dump frame` 输出灰色的 `No active dialog frame`。

```text
/st debug trace
```

按 frame 顺序打印全部对话 frame，`#序号` 从 0 开始，最后一行是当前顶层 frame，每行是 `#序号 脚本:对话 action=动作下标 ticks=已进行游戏刻`；动作开始前 `ticks` 为 `null`，没有任何 frame 时输出灰色的 `No dialog frames`。玩家同时进行多层对话（`goto` 嵌套）时用它看清每一层的进度。

## 挂起与恢复

动作条件求值抛错时，执行动作的玩家会被**挂起**：对话停止推进，错误写入日志，调试模式下广播给全部玩家。访问 `undefined` 的属性、结果不是布尔值、语法非法与状态值类型不受支持都会抛错；未定义的变量求值为 `undefined`，不会抛错，相关条件可能静默为假。`/st check` 表达式抛错只终止当前命令序列，`st_predicate` 抛错时这名玩家不匹配选择器。挂起是有意的保护，防止错误条件反复执行。

恢复方式有三种：修改脚本后执行 `/reload` 使校验和变化、`/st debug suspend` 与 `/st reset`。

```text
/st debug suspend
/st reset
```

修好脚本后执行 `/reload`：脚本解析后的内容（条件、动作、文本、命令）变化时校验和才会改变，同时清空所有已加载玩家的 frame 与挂起标记，玩家需要重新开始对话；只修改注释或空行不改变校验和，挂起标记也不会清空。校验和没有变化时用 `/st debug suspend` 清除挂起标记，它在未挂起时会挂起玩家。`/st reset` 清空执行玩家的全部对话进度、挂起标记与允许列表。挂起标记保存在玩家状态里，校验和不变时，玩家断线重连与服务器重启后仍然处于挂起状态。

## 排查清单

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `/reload` 后脚本没生效 | 脚本文法错误，整个数据包加载失败，旧脚本继续工作 | 看错误信息里的行号，修改后重新加载 |
| 脚本 ID 冲突报错 | 不同命名空间产生了相同的脚本 ID | 移动文件或重命名，保持路径唯一 |
| 点击旧对话文本报 `Unknown action token` | token 表在重载后变化；允许集合只保存在进程内存，服务器重启后为空；压入新对话、弹出对话（包括 `return`）、`return all` 与 `/st reset` 会替换或清空允许集合，目标 token 不在其中 | 重新接收新的对话文本或重新进入对话；已使用过的非 `repeatable` token 报 `Action token was already used` |
| 对话卡住不动 | 动作条件求值出错，玩家被挂起 | 用 `/st debug dump frame` 看 `suspended`；没有进行中的对话时先确认玩家还有 frame，修复脚本后执行 `/reload`，校验和没有变化时再用 `/st debug suspend` 清除挂起 |
| 对话停在等待 | 不带数字的 `wait` 会永久等待，属于设计中的暂停 | 用 `/st debug dump frame` 或 `/st debug trace` 确认当前动作停在等待，检查是否漏写了游戏刻数；有意暂停时按设计推进对话 |
| `goto` 报 `Dialog is not allowed by the current frame` | 当前对话设置了 `expect` 限制，目标不在允许列表里 | 检查 `expect` 的引用 |
| `check` 报 `Check failed` | 表达式结果为假，序列有意终止 | 属于正常行为，检查条件是否写对 |
| 玩家断线重连后对话消失 | 断线期间脚本内容变化，校验和不一致，进度清空 | 内容变化会清空全部对话进度，让玩家重新开始 |

日志文件在服务端或客户端的 `logs/latest.log`，Storyteller 的日志带 `storyteller` 前缀。
