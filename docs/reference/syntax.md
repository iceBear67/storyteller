# 脚本文法

## 文件位置与脚本 ID

- **重载监听器**：`storyteller:dialog_scripts`
- **文件路径**：`data/<命名空间>/dialog/**/*.txt`
- **脚本 ID**：文件相对 `dialog/` 的路径去掉 `.txt` 后缀。例如 `data/village/dialog/chapter/one.txt` 的脚本 ID 为 `chapter/one`。
- **全局唯一性**：**命名空间不参与脚本 ID**。不同命名空间下产生相同脚本 ID 会导致整次数据包重载失败。

## 行类型与转义

解析器逐行读取文本，每行属于以下 4 类之一：

| 行类型 | 形态 | 说明 |
| --- | --- | --- |
| 空行 | 仅含空白字符 | 忽略，不参与脚本校验和 |
| 注释行 | 以 `#` 开头（忽略前导空白） | 忽略，不参与脚本校验和 |
| 分界线 | `--- <对话名称>` | 开启新的子对话 |
| 动作行 | `[(条件)] <动作>` | 对白动作或命令动作 |

### 转义规则

正文中**只有** `\#`（字面 `#`）与 `\$`（字面 `$`）具有转义含义，其他 `\x` 均按原样保留：

- **`:` 无转义**：`\:` 仍会切分说话人并在说话人名中保留 `\`。旁白需要冒号时使用全角 `：`。
- **`&` 无转义**：后跟合法颜色/样式代码时必按样式解析，其余按字面保留。
- **旁白行首限制**：无说话人的旁白行首不能以 `(`、`[` 或 `---` 开头（无转义）；以 `#` 开头需写作 `\#`。

## 分界线与对话引用

- **语法**：`--- <对话名称>`（自动去掉两端空白）。
- **命名约束**：对话名称不能为空，不能包含空白字符或半角冒号 `:`，不能与当前脚本 ID 或同文件内已有子对话重名。
- **默认对话**：第一个分界线之前的内容为默认对话，名称与脚本 ID 相同。
- **引用格式**：`[脚本ID:]对话名称`（对应 [DialogRef.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/DialogRef.kt)）。
  - 省略 `脚本ID:` 时，解析为当前顶层对话所在脚本下的同名对话。
  - 玩家当前无进行中对话时，必须写全 `脚本ID:对话名称`，否则报 `Invalid dialog reference`。

## 动作行与条件前缀

- **语法**：`[(表达式)] 动作`
- 前导条件使用圆括号按嵌套配对解析；表达式去掉两端空白后不能为空；闭括号 `)` 后必须紧跟动作内容。
- 剥离前导条件与空白后：
  - 以 `[` 开头 → **命令动作**；
  - 其余 → **对白动作**。

## 命令动作

- **语法**：`[命令序列] [@选择器] [#行尾注释]`
- 方括号按嵌套深度配对，允许内部出现带方括号的原版选择器（如 `@e[type=zombie]`）。
- 右括号 `]` 之后仅允许可选的执行者选择器与 `#` 行尾注释。
- `]` 之后的 `\#` 不会阻止注释截断；`[...]` 内部的 `#` 属于命令本身，不触发行尾注释。

## 对白动作

- **语法**：`[人物:] 正文 [空白 @观众选择器] [[点击命令序列] [空白 @点击选择器]]`

### 解析优先级

剥离前导条件后，按严格顺序执行以下 4 步：

1. **截断行尾注释**：在整行第一个未转义 `#` 处截断。
   - 因此点击命令和内联命令内部**不能出现未转义 `#`**（会被截断并报缺失 `]` 或 `$`）；写 `\#` 会把反斜杠一并带入命令。命令必须含 `#` 时请改用独立命令动作。
2. **切分说话人**：按第一个半角 `:` 分隔人物与正文，人物去空白后不可为空。
   - **易错点**：无说话人的旁白/选项行中，点击命令、内联命令或选择器里出现的 `:`（例如 `&f▶ 接受 [goto quest:accepted]`）也会被当成说话人分隔符。同脚本内应省略脚本 ID（`[goto accepted]`）。
3. **识别末尾点击命令**：仅当剩余内容以配对的 `]`（或 `] @点击选择器`）结尾时，识别为点击命令；未配对的 `[` 保留为普通文本。
4. **识别观众选择器**：正文末尾（点击命令之前）以空白引导、以 `@` 开头且内部无空白的词。
   - 仅单个 `@` 会按正文保留，并阻止后续点击命令识别；
   - `@` 前无空白（如邮箱 `a@b.com`）按普通文本保留。

### 正文片段

对白正文由以下片段组成：

- **字面文本**与转义 `\#`、`\$`。
- **颜色与样式代码**：`&0`–`&9`、`&a`–`&f`、`&k`（混淆）、`&l`（粗体）、`&m`（删除线）、`&n`（下划线）、`&o`（斜体）、`&r`（重置），不区分大小写，仅作用于当前行。
- **内联命令**：`$命令序列$`（内容不可为空）。渲染时执行一次并按序拼接输出；命令报错时将错误文本直接拼进正文（如 `Unknown state key`）。
  - **禁止**在内联命令中使用流程与写状态命令：`expect`、`check`、`goto`、`return`、`wait`、`set`、`del`、`add`、`sub`（含 `state set/del/add/sub` 以及被 `try` 包裹的上述命令），加载期报 `Flow command cannot be used in an inline command`。允许只读命令 `get`、`size`、`try get`/`try size` 及原版查询命令。

### 说话人显示与配色

- 渲染器链为 [NpcDialogueTextRenderer.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/runner/NpcDialogueTextRenderer.kt) 包裹 [SimpleDialogueTextRenderer.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/runner/SimpleDialogueTextRenderer.kt)。
- **有说话人**：显示 `人物: 正文`（正文白色）。
  - 若 `NpcRegistry` 存在纯文本名匹配的 NPC，则替换为该 NPC 带样式的 `name`；
  - 否则按本次服务器运行中首次出现顺序循环分配 7 种内置颜色（第 8 个复用第 1 个，停服重置）。
- **无说话人（旁白）**：整行灰色。

## 命令序列、裸名、`repeatable` 与 `wait`

- **语法**：`["repeatable" ";"] 命令 { ";" 命令 }`。每条命令去两端空白且不可为空；字面分号写成 `\;`（在 JSON 字符串中需双反斜杠写成 `\\;`）。
- **裸名自动补前缀**（[CommandExecutor.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/runner/CommandExecutor.kt)，在对话脚本、触发实体与自定义物品交互中统一生效）：
  - `expect`、`check`、`goto`、`return`、`try` → 自动补 `st `
  - `set`、`get`、`del`、`add`、`sub`、`size` → 自动补 `state `
  - 若需调用原版同名命令（例如原版 `return`），需置于 `execute ... run` 之后。
- **选择器**：默认 `@s`，必须以 `@` 开头且不含空白。匹配多实体时对每个实体执行整条序列；Storyteller 脚本命令遇到非玩家实体会报错，原版命令正常以该实体为源执行。
- **`repeatable`**：仅作为点击命令序列的第 1 条被识别为修饰符，且后面必须至少跟 1 条命令，用于解除单次点击限制。出现在独立命令动作第 1 条（或 `wait` 拆分后的某段第 1 条）会导致加载失败；出现在非第 1 条位置按未知命令处理。
- **`wait`**：对话动作关键字（非 Minecraft 命令），**仅允许用于独立命令动作**，禁止用于点击命令：
  - `wait`：永久等待；
  - `wait <非负整数>`：等待指定游戏刻。

## 加载期后处理（Passes）

`DialogScriptRegistry` 解析完原始脚本后按顺序执行两个 Pass：

1. **`WaitActionPass`**：
   - 截断 `return` 之后的同序列命令（独立命令动作与点击命令均截断）。
   - 将命令序列中的 `wait` 拆分为独立的等待动作。拆分前后的命令段均成为独立动作，各自保留原条件与选择器，段间按 `intervalTicks` 推进，`check` 失败仅终止所在段。
2. **`CommandTokenPass`**：
   - 将所有独立命令动作与点击命令按 `(选择器, 命令序列, repeatable)` 计算 SHA-256 前 32 位十六进制作为 token 注册到 [CommandTokenRegistry.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/dialog/CommandTokenRegistry.kt)（相同内容复用同一 token）。

### 选择器校验时机

- 命令动作选择器与观众选择器：在**数据包加载期**解析，非法直接报错导致重载失败。
- 点击命令选择器：在**玩家点击时**解析。

## 常见解析与加载错误表

任意下表错误均会导致整次 `/reload` 失败并保留旧数据（详细行号见 `logs/latest.log`）：

| 错误信息 | 阶段 | 原因 |
| --- | --- | --- |
| `Divider is missing a dialog name` | 解析 | `---` 后缺少对话名称 |
| `Invalid dialog name` | 解析 | 对话名称含空白或冒号 |
| `Duplicate dialog name` | 解析 | 同文件内子对话重名或与脚本 ID 同名 |
| `Condition is missing a closing parenthesis` | 解析 | 条件括号未闭合 |
| `Condition is empty` | 解析 | `()` 内为空 |
| `Condition is not followed by an action` | 解析 | 条件后无动作内容 |
| `Command action is missing a closing bracket` | 解析 | `[...` 缺少闭合 `]` |
| `Unexpected content after command action` | 解析 | `]` 后出现非选择器、非注释的额外内容 |
| `Invalid selector` | 解析 | 加载期校验的选择器语法无效 |
| `Speaker is empty` | 解析 | 行首直接以 `:` 开头 |
| `Inline command is missing a closing $` | 解析 | `$...` 未闭合（常因行内 `#` 提前截断） |
| `Flow command cannot be used in an inline command` | 解析 | 内联命令中使用了流程或写状态命令 |
| `Command is empty` | 解析 | 命令序列含空段（如 `;;` 或末尾多余 `;`） |
| `Invalid wait timeout` | Pass | `wait` 参数不是非负整数 |
| `wait cannot be used in a click command` | Pass | 在点击命令中使用了 `wait` |
| `repeatable can only be used in a click command` | Token 化 | 独立命令动作首位出现 `repeatable`（不带行号） |
| `repeatable must be followed by a command` | Token 化 | 点击命令只有 `repeatable` 无后续命令（不带行号） |
