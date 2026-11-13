# 脚本函数

数据包里的 JavaScript 代码，可以按名字用命令运行。适合放置重复使用的逻辑：发放任务奖励、累计数值、读取参数后修改状态。

## 文件位置与名称

脚本放在 `data/<命名空间>/scripts/` 下，扩展名为 `.mjs`，允许子目录。每个文件是一个 ES 模块，用 `export function` 导出函数。函数名称由数据包命名空间与导出名组成：

- `data/quest/scripts/village.mjs` 里 `export function greet(...)` 导出的函数名称是 `quest:greet`。
- `data/quest/scripts/tick.mjs` 里 `export function tick(...)` 导出的函数名称是 `quest:tick`。

一个文件可以导出多个函数，它们共享同一个模块作用域。文件路径只用于日志与错误信息，不影响函数名称。

同一命名空间内两个文件导出同名函数会让整次数据包重载失败；不同命名空间可以导出同名函数。

模块只能导出函数。导出常量或对象会失败，`export default` 会失败，没有任何导出的模块也会失败。

`import` 不受支持，含 `import` 的文件会在加载时失败。

模块顶层代码在加载时执行一次，用于发现导出；第一次运行模块里的函数时会再次执行一次。顶层代码不能读取 `state`、`globalState`、`param`、`ctx`，这些名字只在导出的函数里可用。顶层声明的变量由模块内的全部函数共享。

## 运行

```text
/st run <命名空间>:<函数名> [<参数>]
```

参数是 NBT 复合标签，省略时是空对象。命令需要管理员权限。返回值作为命令结果，可以配合 `execute store result`：

```text
/st run quest:greet {name:"Steve",visits:2}
execute store result score Steve quest.visits run st run quest:greet {visits:1}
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

`state` 与 `globalState` 都可以读写。`state` 读取玩家状态里没有的键时会继续在 `globalState` 里查找，玩家自己的同名键优先；写入仍然只进入玩家状态。两边都没有的键得到 `undefined`；写入 `undefined` 或 `null` 删除键。嵌套对象与数组可以原地修改，修改会写回状态，并在下一次保存时写入世界存档：

```js
export function greet(state, globalState, param, ctx) {
    state.visits = (state.visits ?? 0) + 1;
    state.lastVisitor = { name: param.name, visits: state.visits };
    globalState.totalVisits = (globalState.totalVisits ?? 0) + 1;
    return state.visits;
}
```

玩家状态里的 `dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 不能读取或写入。`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 只读。写入这些名称会让命令失败。

`param` 是只读的 NBT 视图，对象、数组、数值与字符串按 NBT 的类型转换。修改 `param` 会让命令失败。

`ctx` 是只读对象：

| 成员 | 内容 |
| --- | --- |
| `ctx.source` | 命令来源 `CommandSourceStack`，可以调用其公开方法 |
| `ctx.player` | 执行玩家，命令来源不是玩家时为 `null` |
| `ctx.server` | 服务器 |
| `ctx.scriptId` | 当前函数名称，格式为 `<命名空间>:<导出名>` |
| `ctx.frame` | 当前对话 frame，没有进行中的对话时为 `null`。字段为 `scriptId`、`dialogId`、`actionIndex`、`actionTicks`、`intervalTicks`、`nextActionTick`；`intervalTicks` 可以写入 |

## 类型转换

写入状态时，JavaScript 的布尔、字符串、数字、数组与普通对象会转换为状态存储支持的类型。整数按 `Int`、`Long` 的顺序选择，带小数的数字存为 `Double`。非有限数字、数组或对象里的 `null`、函数与宿主对象会被拒绝。转换深度上限为 64。

从状态读取的数值在 JavaScript 里都是数字：`Byte`、`Short`、`Int`、`Long`、`Float`、`Double` 的类型区别会消失。超过 2^53 的整数会损失精度。`Date` 这类没有可枚举属性的对象写入后会变成空对象。

## 错误与重载

脚本语法错误与模块顶层错误会让整次数据包重载失败，日志里带文件位置、行号与列号，旧脚本继续使用。导出值不可执行、使用默认导出、模块没有导出、同一命名空间函数名称重复同样会让重载失败。运行期错误会让命令失败并在日志里记录完整异常，服务器继续运行。

所有脚本共用一个 JavaScript 全局对象。需要跨调用保留的数据写进 `state` 或 `globalState`；`globalThis` 上的内容会在脚本之间、玩家之间保留，不适合存放玩家数据。

脚本没有超时。`while (true) {}` 会阻塞服务器。
