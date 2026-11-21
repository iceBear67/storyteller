# 脚本函数

数据包里的 JavaScript 代码，可以按名字用命令运行。适合放置重复使用的逻辑：发放任务奖励、累计数值、读取参数后修改状态。

## 文件位置与名称

脚本放在 `data/<命名空间>/scripts/` 下，扩展名为 `.mjs`，允许子目录。注册表监听 ID 为 `storyteller:script_functions`。每个文件是一个 ES 模块，用 `export function` 导出函数。函数名称由数据包命名空间与导出名组成：

- `data/quest/scripts/village.mjs` 里 `export function greet(...)` 导出的函数名称是 `quest:greet`。
- `data/quest/scripts/tick.mjs` 里 `export function tick(...)` 导出的函数名称是 `quest:tick`。

一个文件可以导出多个函数，它们共享同一个模块作用域。文件路径只用于日志与错误信息，不影响函数名称。

同一命名空间内两个文件导出同名函数会让整次数据包重载失败；不同命名空间可以导出同名函数。

每个导出值必须是可调用的函数。导出普通常量、对象或 `export default` 会失败；用 `const` 或 `let` 绑定箭头函数或函数表达式可以正常导出。没有任何导出的模块也会失败。

`import` 不受支持，含 `import` 的文件会在加载时失败。

模块顶层代码在加载时执行一次，用于发现导出；这次执行在独立的临时上下文里完成，加载结束即丢弃，它写入 `globalThis` 或顶层变量的内容不会保留到运行时。第一次运行模块里的函数时会在运行时上下文中再次执行模块的顶层代码，之后同一模块的函数共用这次执行声明的变量。顶层代码不能读取 `player`、`global`、`view`、`param`、`ctx`，这些名字只在导出的函数里可用。

## 运行

```text
/st run <命名空间>:<函数名> [<参数>]
```

参数是 NBT 复合标签，省略时是空对象。命令需要管理员权限。返回值作为命令结果，可以配合 `execute store result`：

```text
/st run quest:greet {name:"Steve",visits:2}
execute store result score Steve quest.visits run st run quest:greet {visits:1}
```

`/st run` 调用的函数必须同步返回结果。返回 -2147483648 到 2147483647 之间的数值时结果就是该值；返回布尔值时 `true` 为 `1`、`false` 为 `0`；返回 `null`、`undefined` 或不返回值时结果为 `1`。带小数部分的数值、超出该范围的数值、字符串、对象与 Promise 都会让命令失败。

## 运行时变量

脚本函数收到一个对象，用解构模式取出需要的成员，不需要的成员可以省略：

```js
export function greet({ player, global, view, param, ctx }) {
    // ...
}
```

| 名字 | 内容 |
| --- | --- |
| `player` | 执行玩家的状态，包含六个只读 frame 变量。命令来源不是玩家时为 `null` |
| `global` | 全局状态 |
| `view` | `player` 与 `global` 合并后的只读视图，玩家同名键优先 |
| `param` | 命令传入的参数，只读 |
| `ctx` | 命令上下文 |

以上成员只适用于 `/st run`。传入的参数对象只读，不能给成员赋值、添加成员或删除成员。`settings.json` 的 `load` 列出的函数在数据包加载时执行，只收到一个 `config` 参数，用它注册行为与技能，返回值被忽略；它们同步抛出的脚本异常会让整次数据包重载失败，返回 Promise 时加载流程不会等待异步部分。格式见 [NPC 行为](./npc-behavior)。

`player` 与 `global` 都可以读写。`player` 包含玩家自己的键与六个只读 frame 变量，不读取全局状态；玩家没有的键得到 `undefined`。`view` 读取玩家状态与全局状态的合并结果，玩家同名键优先；它同时提供六个只读 frame 变量，以及与条件表达式相同的只读 `global` 映射。`view` 读取当前状态，写入 `player` 或 `global` 后再次读取会得到新值。没有玩家来源时 `player` 为 `null`，`view` 只含全局状态与 `global` 映射。

`player` 与 `global` 的嵌套对象和数组可以原地修改，修改会写回对应的状态，并在下一次保存时写入世界存档：

```js
export function greet({ player, global, view, param }) {
    player.visits = (player.visits ?? 0) + 1;
    player.lastVisitor = { name: param.name, visits: player.visits };
    global.totalVisits = (global.totalVisits ?? 0) + 1;
    return view.quest_done === true ? 1 : 0;
}
```

`player` 里的 `dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 不能读取或写入。六个 frame 变量 `currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 只读，只在玩家有进行中的对话时提供；`actionTicks` 在动作开始前、动作的第一个游戏刻与两个动作之间没有 frame 值，从动作的第二个游戏刻起读取到已经过的游戏刻数；没有 frame 值时，`player` 与 `view` 的读取会继续查找状态里的同名键，`view` 先查玩家状态再查全局状态，同名键也不存在时得到 `undefined`。向 `player` 写入这些名称会让命令失败；三个内部名字不会作为 `view` 的顶层成员出现，即使全局状态里有同名键；`view.global` 直接映射全局状态，其中的同名键仍然可以读取。`view` 的任意层级都拒绝写入。

`param` 是只读的 NBT 视图，对象、数组、数值与字符串按 NBT 的类型转换。修改 `param` 会让命令失败。

`ctx` 是只读对象：

| 成员 | 内容 |
| --- | --- |
| `ctx.source` | 命令来源 `CommandSourceStack`，可以调用其公开方法 |
| `ctx.player` | 执行玩家，命令来源不是玩家时为 `null` |
| `ctx.server` | 服务器 |
| `ctx.scriptId` | 当前函数名称，格式为 `<命名空间>:<导出名>` |
| `ctx.frame` | 当前对话 frame，没有进行中的对话时为 `null`。字段为 `scriptId`、`dialogId`、`actionIndex`、`actionTicks`、`intervalTicks`、`nextActionTick`；动作开始前、动作的第一个游戏刻与两个动作之间，`actionTicks` 为 `null`；`intervalTicks` 可以写入，值必须是大于等于 0 的整数，写入后玩家状态会被标记为需要保存，新值在下一个动作完成、计算 `nextActionTick` 时生效。其余五个字段只能读取，给它们赋值或删除任何字段都会让命令失败 |

## 类型转换

写入状态时，JavaScript 的布尔、字符串、数字、数组与普通对象会转换为状态存储支持的类型。有限数值按 `Int`、`Long` 的顺序选择存储类型；超出 `Long` 范围的数值与带小数部分的数值都存为 `Double`。数组元素不能为 `null` 或 `undefined`，写入会失败；普通对象里值为 `null` 或 `undefined` 的成员会被跳过，结果里没有该成员。非有限数字、函数与宿主对象会被拒绝。转换深度上限为 64。

把状态键赋值为 `null` 或 `undefined` 会删除该键，嵌套对象的成员同样如此；也可以用 `delete player.key`、`delete global.key` 或 `delete player.obj.key` 删除键。删除不存在的键不会报错，也不会把状态标记为需要保存。

从状态读取的数值在 JavaScript 里都是数字：`Byte`、`Short`、`Int`、`Long`、`Float`、`Double` 的类型区别会消失。超过 2^53 的整数会损失精度。`Date` 这类没有可枚举属性的对象写入后会变成空对象。

## 错误与重载

脚本语法错误与模块顶层错误会让整次数据包重载失败，日志里带文件位置、行号与列号，旧脚本继续使用。导出值不可执行、使用默认导出、模块没有导出、同一命名空间函数名称重复同样会让重载失败。运行期错误会让命令失败并在日志里记录完整异常，服务器继续运行。

所有脚本共用一个 JavaScript 全局对象。需要跨调用保留的数据写进 `player` 或 `global`；`globalThis` 上的内容会在脚本之间、玩家之间保留，不适合存放玩家数据。服务器运行期间的数据包重载不会清空 `globalThis`；服务器停止时清空，下次启动重新创建。重载成功后，脚本模块会在下一次被调用时重新求值，模块顶层变量恢复初始值。

`player`、`global` 与 `view` 只在本次调用内有效，调用结束后再读取会失败，不能存进 `globalThis` 供后续调用使用；需要跨调用保留数据时把普通值复制进 `player` 或 `global`。`param` 与 `ctx` 在调用结束后仍然可以读取，但它们保存的是上一次调用的参数与命令来源，同样不要存进 `globalThis`。

脚本没有超时。`while (true) {}` 会阻塞服务器。
