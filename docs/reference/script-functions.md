# 脚本函数

数据包里的 JavaScript 代码，可以按名字用命令运行。适合放置重复使用的逻辑：发放任务奖励、累计数值、读取参数后修改状态。

## 文件位置与名称

脚本放在 `data/<命名空间>/scripts/` 下，扩展名为 `.js`，允许子目录。脚本名称是文件路径相对于 `scripts/` 去掉扩展名的部分，命名空间不参与名称：

- `data/quest/scripts/village/greet.js` 的名称是 `village/greet`。
- `data/quest/scripts/tick.js` 的名称是 `tick`。

不同命名空间使用相同的相对路径会让整次数据包重载失败。

文件内容作为函数体执行，可以直接使用 `return`、声明局部变量与函数。`import` 与 `export` 会让脚本加载失败。

## 运行

```text
/st run <脚本> [<参数>]
```

参数是 NBT 复合标签，省略时是空对象。命令需要管理员权限。返回值作为命令结果，可以配合 `execute store result`：

```text
/st run village/greet {name:"Steve",visits:2}
execute store result score Steve quest.visits run st run village/greet {visits:1}
```

脚本返回整数时结果就是该整数；返回布尔值时 `true` 为 `1`、`false` 为 `0`；不返回值时结果为 `1`。返回小数或其他类型会让命令失败。

## 运行时变量

脚本函数有四个参数，直接按名字使用：

| 名字 | 内容 |
| --- | --- |
| `state` | 执行玩家的状态。命令来源不是玩家时为 `null` |
| `globalState` | 全局状态 |
| `param` | 命令传入的参数，只读 |
| `ctx` | 命令上下文 |

`state` 与 `globalState` 都可以读写。读取不存在的键得到 `undefined`；写入 `undefined` 或 `null` 删除键。嵌套对象与数组可以原地修改，修改会写回状态，并在下一次保存时写入世界存档：

```js
state.visits = (state.visits ?? 0) + 1;
state.lastVisitor = { name: param.name, visits: state.visits };
globalState.totalVisits = (globalState.totalVisits ?? 0) + 1;
return state.visits;
```

玩家状态里的 `dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 不能读取或写入。`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 只读。写入这些名称会让命令失败。

`param` 是只读的 NBT 视图，对象、数组、数值与字符串按 NBT 的类型转换。修改 `param` 会让命令失败。

`ctx` 是只读对象：

| 成员 | 内容 |
| --- | --- |
| `ctx.source` | 命令来源 `CommandSourceStack`，可以调用其公开方法 |
| `ctx.player` | 执行玩家，命令来源不是玩家时为 `null` |
| `ctx.server` | 服务器 |
| `ctx.scriptId` | 当前脚本名称 |

## 编辑器补全

使用 VS Code 与[工具链扩展](./toolchain.md)时，`data/<命名空间>/scripts/` 下的 `.js` 文件在 `state.` 与 `globalState.` 之后补全数据包里由对话脚本 `update`、`delete` 使用过的状态键，类型推断与对话条件相同。`state["` 与 `globalState['` 形式的方括号访问可以补全包含 `-`、`.` 等字符的键。项目配置 `editor.scriptCompletion` 或 VS Code 设置 `storyteller.editor.scriptCompletion` 可以关闭这项补全，缺省开启。

## 类型转换

写入状态时，JavaScript 的布尔、字符串、数字、数组与普通对象会转换为状态存储支持的类型。整数按 `Int`、`Long` 的顺序选择，带小数的数字存为 `Double`。非有限数字、数组或对象里的 `null`、函数与宿主对象会被拒绝。转换深度上限为 64。

从状态读取的数值在 JavaScript 里都是数字：`Byte`、`Short`、`Int`、`Long`、`Float`、`Double` 的类型区别会消失。超过 2^53 的整数会损失精度。`Date` 这类没有可枚举属性的对象写入后会变成空对象。

## 错误与重载

脚本语法错误会让整次数据包重载失败，日志里带脚本名称、行号与列号，旧脚本继续使用。运行期错误会让命令失败并在日志里记录完整异常，服务器继续运行。

所有脚本共用一个 JavaScript 全局对象。需要跨调用保留的数据写进 `state` 或 `globalState`；`globalThis` 上的内容会在脚本之间、玩家之间保留，不适合存放玩家数据。

脚本没有超时。`while (true) {}` 会阻塞服务器。
