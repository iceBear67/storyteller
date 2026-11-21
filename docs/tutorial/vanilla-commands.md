# 跟原版命令交互

Storyteller 的玩家状态可以进入任意原版命令。模组向原版实体选择器注册了三个字段：`st_key`、`st_value` 与 `st_predicate`。任何接受实体选择器的命令都能用它们按状态筛选玩家。

## st_key：按键名筛选

`st_key=<键名>` 匹配玩家状态或全局状态里存在这个键的玩家。玩家自己的同名键优先；全局状态里的键对所有玩家都存在：

```text
tellraw @a[st_key=quest_accepted] {"text":"你有任务在身。"}
```

这条命令把消息发给所有接过委托的玩家，没有这个键的玩家不会收到。

## st_value：按值筛选

`st_value=<值>` 匹配状态值转成文本后与给定字面量相等的玩家。它必须写在同一个选择器里 `st_key` 的后面，两边配合使用。玩家状态里没有这个键时读取全局状态：

```text
give @a[st_key=chapter,st_value=2] diamond 1
```

这条命令给所有 `chapter` 值为 `2` 的玩家发一颗钻石。`st_key` 与 `st_value` 的值由命令解析器按字符串读取：不加引号时只接受英文字母、数字、下划线、连字符、点和加号。值里含空格、逗号、冒号、斜杠、`!`、`=` 等字符时用引号包裹，例如 `st_value='minecraft:overworld'`。

## st_predicate：按表达式筛选

`st_predicate=<表达式>` 对每个玩家求值条件表达式，返回 `true` 才匹配。表达式必须返回布尔值；返回其他类型或求值出错（语法错误、访问 `undefined` 的成员、调用不存在的函数、类型错误等）时该玩家不匹配，把错误写入日志，开启调试模式时把红色消息广播给所有在线玩家。

表达式里的变量与对话脚本的动作条件相同：玩家状态的键名直接作为变量，玩家没有的键继续在全局状态里查找，全局状态也可以通过 `global` 对象访问。玩家有进行中的对话时，还能读取顶层 frame 的六个变量 `currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick`；其中 `actionTicks` 在动作开始前不存在。

`st_key` 与 `st_value` 只读取玩家状态与全局状态的原始键，读不到这六个变量。例如：

```text
execute if entity @a[st_predicate="quest_accepted == true"] run say 有人接了委托
tp @a[st_predicate="chapter == 1"] 100 64 -30
```

表达式含空格、逗号、`!`、`&&`、`||`、`=`、括号等字符时用引号包裹；只含英文字母、数字、下划线、连字符、点和加号的表达式可以不加引号。

## 规则

- 三个字段只匹配玩家，其他实体一律不匹配；
- `st_value` 必须写在同一个选择器里 `st_key` 之后，写在前面会解析失败；
- `st_key` 拒绝内部状态键（`dialogStack`、`dialogScriptChecksum`、`dialogSuspended`）；
- 每个字段在同一个选择器里只能出现一次；同一条命令里的不同选择器可以分别使用。

## 在对话脚本里使用

这三个字段是原版选择器的一部分，所以直接写进对话脚本的命令动作或点击命令即可。比如委托完成后，给所有完成过任务的玩家发奖励：

```text
Bob: 干得漂亮！
[give @a[st_key=quest_done,st_value=true] diamond 1]
Bob: 收下吧，村里人都感谢你。
```

## 调用脚本函数

数据包可以把重复使用的 JavaScript 逻辑写成脚本函数，放在 `data/<命名空间>/scripts/` 下，用 `/st run <命名空间>:<导出名> [<参数>]` 运行。命令需要管理员权限（权限等级 2），普通玩家无法执行。

脚本文件必须以 `.mjs` 结尾，其他扩展名的文件会被忽略。函数名称由文件所在命名空间与导出名组成：`data/village/scripts/helpers.mjs` 里的 `export function greet` 对应 `village:greet`，文件路径与文件名不影响函数名称。每个文件是一个 ES 模块，用 `export function` 导出函数，一个文件可以导出多个函数。

模块的每个导出值必须是可调用的函数：`export function`、用 `const` 或 `let` 绑定箭头函数或函数表达式都能导出；`export default`、导出普通常量或对象、没有任何导出的模块都会让整次数据包重载失败，同一命名空间内两个文件导出同名函数也会失败。脚本不能使用 `import`；需要复用的代码放在同一个模块里，通过导出函数调用。

参数是 NBT 复合标签，脚本里通过 `param` 读取。返回值可以配合 `execute store result` 使用：不返回值或返回 `null` 时结果为 `1`，返回 `true` 为 `1`、`false` 为 `0`，能无损转换成整数的数字原样作为结果；带小数部分的数字、字符串、对象与超出整数范围的数字会让命令失败。

在 `data/village/scripts/greet.mjs` 写入：

```js
export function greet({ player, global, param }) {
    player.greeted = true;
    global.lastVisitor = param.name ?? "unknown";
    return player.greeted ? 1 : 0;
}
```

在命令里运行：

```text
/st run village:greet {name:"Steve"}
execute store result score Steve quest.greeted run st run village:greet {name:"Steve"}
```

脚本函数可以读写玩家状态与全局状态。`player` 是执行命令的玩家；命令来源是控制台、命令方块或没有玩家执行者的数据包函数时，`player` 为 `null`，示例里的 `player.greeted = true` 会失败，可以改用 `global`。示例里的 `Steve` 是计分板目标与参数名字，不决定脚本读写哪名玩家的状态；需要操作指定玩家时，用 `execute as` 切换执行者。函数参数对象里的 `player`、`global`、`view`、`param`、`ctx` 的完整说明见[脚本函数](../reference/script-functions.md)。
