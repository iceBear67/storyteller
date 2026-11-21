# 条件表达式

条件表达式出现在三个地方：动作行开头的 `(表达式)`、脚本命令 `check 表达式`、实体选择器字段 `st_predicate=表达式`。三处的变量相同，`check` 会先把表达式转换成布尔值。NPC 行为与技能的 `when` 使用另一套求值环境与参数，见[NPC 行为](./npc-behavior.md)。

## 求值规则

表达式用 JavaScript（GraalJS）求值。动作条件与 `st_predicate` 要求表达式返回布尔值，返回其他类型视为错误；`check` 先把表达式包成 `Boolean(表达式)`，按 JavaScript 的真值规则得到布尔值，结果为假时命令失败。相同源码的表达式只编译一次。表达式里可以用 JavaScript 的比较、逻辑与算术运算：

```text
(chapter >= 2 && name != "Bob")
(global.quest_done == true)
quest_accepted == null
```

表达式可以访问 `Math`、`JSON`、`Number`、`String`、`Boolean`、`Array`、`Object`、`Date`、`RegExp`、`parseInt`、`parseFloat`、`isNaN`、`isFinite` 以及 `NaN`、`Infinity`、`undefined`；`globalThis`、`console`、`Map`、`Set` 等其他全局对象不可用。直接给变量赋值会让表达式出错；`global` 与状态值在条件里只读，赋值不会写入状态。

## 变量

### 玩家状态

执行玩家的状态键名直接作为变量。玩家状态里没有的键会继续在全局状态里查找，玩家设置过的同名键优先。玩家状态与全局状态都没有这个键时，变量的值是 `undefined`，因此 `键名 == null` 可以判断「还没有这个键」：

```text
(quest_done != null) Bob: 你已经完成了。
(quest_done == null) Bob: 你还没接过这个任务。
```

只有合法的 JavaScript 标识符可以直接作为变量引用；键名含 `-`、`.`、`+`、以数字开头或与 JavaScript 关键字同名时，写在条件里不会按状态键求值。动作条件读取执行动作的玩家，`check` 读取命令当前目标的玩家，`st_predicate` 对选择器匹配到的每个候选玩家分别读取该玩家的状态，非玩家实体不匹配。

`dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 是内部键，不会出现在条件变量里。

### 全局状态

全局状态通过 `global` 对象访问：

```text
(global.chapter == 3)
(global.dialogIntervalTicks > 1)
```

全局状态的键名不是合法 JavaScript 标识符时，用 `global["键名"]` 读取。

### 对话变量

玩家有进行中的对话时，顶层对话的字段作为变量提供：

| 变量 | 含义 |
| --- | --- |
| `currentScriptId` | 当前脚本 ID |
| `currentDialogId` | 当前对话 ID |
| `actionIndex` | 当前动作下标 |
| `actionTicks` | 当前动作已经过的游戏刻；动作开始前读取状态里的同名键 |
| `sessionIntervalTicks` | 当前对话的动作间隔 |
| `sessionNextActionTick` | 下一个动作允许开始的游戏刻 |

对话进行期间，这六个名称优先于玩家状态与全局状态里的同名键；其中 `actionTicks` 在动作开始前由 frame 提供的值为空，此时读取状态里的同名键。没有进行中的对话且状态里没有同名键时，这些变量求值为 `undefined`。相等比较、大小比较与 `== null` 按 JavaScript 规则得到布尔值；算术运算得到 `NaN`，在动作条件与 `st_predicate` 里会因结果不是布尔值而出错。访问 `undefined` 的属性或方法、调用 `undefined` 同样会出错。不要用这六个名称作为状态键。

## 值与 JavaScript 类型

| 状态值类型 | 表达式里的类型 |
| --- | --- |
| 布尔 | `boolean` |
| 整数、小数 | `number` |
| 字符串 | `string` |
| 列表 | 数组 |
| 字符串键映射 | 对象 |

`set` 写入的值是布尔、数字或字符串；列表可以由 `add` 创建和追加元素、由 `sub` 删除元素，也可以由脚本函数或手工编辑的存档写入；映射可以来自脚本函数写入的普通对象或手工编辑的存档。

## 出错行为

表达式求值为假或抛出异常时的表现按出现位置不同：

| 位置 | 行为 |
| --- | --- |
| 动作条件 | 求值为假时跳过该动作，对话继续执行后续动作；表达式抛出异常时玩家被挂起，对话停止推进，错误写入日志，调试模式广播 |
| `check` 命令 | 求值为假时命令失败，序列终止；表达式抛出异常时命令失败，序列终止，错误写入日志，调试模式广播 |
| `st_predicate` | 求值为假或抛出异常时该候选玩家不匹配选择器，抛出异常时错误写入日志，调试模式广播 |

挂起的恢复见[调试与排错](../tutorial/debugging.md)。

## 编辑器支持

VS Code 扩展为对话脚本里动作行开头的 `(表达式)` 提供补全、悬停与 JavaScript 诊断，表达式交给内置的 TypeScript 语言服务处理。`check` 命令与 `st_predicate` 里的表达式没有补全、悬停与诊断。状态键来自工作区对话脚本里的 `set`、`add`、`sub`、`del` 命令，按 `set` 的用法推断类型并作为变量补全；不是合法 JavaScript 标识符的键不会补全，只由脚本函数写入的键没有补全，还会被诊断报告为未定义标识符。全局键既作为 `global` 对象的属性提供，也作为顶层变量提供，玩家同名键优先。六个 frame 变量按 `string | undefined` 或 `number | undefined` 提供。详见[工具链](./toolchain.md)。
