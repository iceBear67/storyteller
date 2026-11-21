# 工具链

Storyteller 的开发工具链由两部分组成：VS Code 扩展提供对话脚本的编辑体验，`stc` 命令行提供语言服务器、工作区检查、格式化与打包部署。

## VS Code 扩展

### 安装与设置

安装 Storyteller Dialog LSP 扩展后，`data/*/dialog/` 下的 `.txt` 文件自动识别为对话脚本，提供语义高亮、诊断、转到定义与重命名。

`storyteller.stcPath` 设置指定 `stc` 可执行文件的位置：

- 留空：在 `PATH` 里查找 `stc`；
- 绝对路径：直接使用；
- 带分隔符的相对路径：按第一个工作区文件夹解析；
- 不带分隔符的命令名：在 `PATH` 里查找该命令。

修改设置后语言服务器自动重启，不需要重载窗口。

扩展通过 `stc fmt -` 注册文档格式化，编辑器里的格式化命令处理当前文档，未保存的修改同样参与格式化。

扩展向 VS Code 任务系统注册 `storyteller.watch` 任务，在工作区文件夹中运行 `stc build --watch`，并按编辑器当前主题传入日志配色选项。`build.watch.outputWorldDir` 未配置时，任务弹出带 `Select World` 动作的警告。该动作调用 `Storyteller: Select Minecraft World` 命令；命令列出本机最近 10 秒内收到的世界广播，按接收时间从新到旧排列，把选中世界的相对路径写入该工作区的 `.stc/overrides.json`。世界广播由 `config/storyteller.json` 的 `announceWorld` 控制，见[配置](./configuration.md)。

### 条件表达式的类型支持

条件表达式内部由 VS Code 内置的 TypeScript 语言服务处理。扩展把脚本转换成带 JSDoc 类型声明的虚拟 JavaScript 文档，并根据 `editor.lintCondition` 使用 `// @ts-check` 或 `// @ts-nocheck`，因此：

- 表达式按 JavaScript 解析，补全、悬停与诊断都可用；
- TypeScript 专属写法（类型断言、类型标注）作为语法错误报告；
- 状态键按工作区内 `set [global] 键名 值`、`add`、`sub`、`del` 与对应的 `state` 形式收集并推断类型：推断前去掉首尾空白与成对的单引号或双引号，布尔值推断为 `boolean`，整数与小数都推断为 `number`，字符串为 `string`，同一键出现不同种类或只被 `add`、`sub`、`del` 使用时为 `any`；`get` 与 `size` 不贡献键名；只有符合 JavaScript 标识符或属性名的键会出现在补全里；全局键既作为 `global` 对象的属性补全，也作为顶层变量补全，同名时 frame 变量优先于玩家键，玩家键优先于全局键；
- 六个 frame 变量 `currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 固定补全，类型为 `string | undefined` 或 `number | undefined`。

状态键只按是否出现收集，不分析先后顺序与分支；命令读取已打开文档的内容，未保存的修改同样生效。

`editor.lintCondition` 可以写在工作区 `stc.json` 或 `.stc/overrides.json` 中，VS Code 设置 `storyteller.editor.lintCondition` 的优先级从高到低为工作区文件夹值、工作区值、项目配置、用户值、缺省值。缺省为 `true`；关闭诊断后补全与悬停仍然可用。

## stc 命令行

### 工作区

`stc` 以目录作为工作区：

```text
<工作区>/
├── pack.mcmeta
├── assets/
│   └── <命名空间>/
└── data/
    └── <命名空间>/
```

工作区的 `pack.mcmeta` 使用 stc 自己的结构：`pack.description` 由两个包共用，`pack.resourcepack` 与 `pack.datapack` 分别保存资源包与数据包的元数据：

```json
{
  "pack": {
    "description": "Example pack",
    "resourcepack": { "min_format": [97, 1], "max_format": [97, 1] },
    "datapack": { "min_format": [121, 0], "max_format": [121, 0] }
  }
}
```

构建时两个元数据各自与 `pack.description` 合并，写入生成的 `pack.mcmeta`。`pack.description`、`pack.resourcepack` 与 `pack.datapack` 都是必需字段；字段缺失、为 `null`，或者 `pack.resourcepack`、`pack.datapack` 对象为空时，`stc build`、`stc lint` 与把目录作为工作区的 `stc fmt` 在读取工作区时失败。

### 工作区配置

工作区根目录可以放置 `stc.json` 与 `.stc/overrides.json`，两个文件都可省略。文件使用带点号的扁平键名，先读取 `stc.json`，再用 `overrides.json` 的同名键覆盖。相对路径按工作区根目录解析，绝对路径保持原值。`null`、空字符串、类型错误与无效 JSON 会让读取该键的工具报错，未知键忽略。

| 键 | 缺省值 | 作用 |
| --- | --- | --- |
| `pack.assetsDirectory` | `assets` | 资源包源目录，`build` 与 `--watch` 使用 |
| `pack.dataDirectory` | `data` | 数据包源目录，`lint`、`build`、`fmt` 与语言服务器共用 |
| `build.watch.outputWorldDir` | 空 | `stc build --watch` 未传 `--world` 时部署到的存档目录 |
| `editor.lintCondition` | `true` | VS Code 扩展是否对条件表达式执行 JavaScript 诊断 |

`pack.assetsDirectory` 与 `pack.dataDirectory` 不能等于工作区根目录，也不能位于 `build/` 下。`editor.lintCondition` 由 VS Code 扩展读取；三个路径键由 `stc` 读取，其中 `build.watch.outputWorldDir` 也由扩展的 `storyteller.watch` 任务读取。`.stc/` 只保存本机配置，不应纳入版本控制。

把 `pack.dataDirectory` 改到名称不是 `data` 的目录后，扩展默认注册的 `data/*/dialog/` 文件关联不会匹配脚本位置，需要在编辑器里手动把脚本关联到 `storyteller-dialog` 语言。

### lint

```bash
stc lint [--data <目录>] [工作区]
```

检查数据包目录（缺省为工作区的 `data/`）下 `<命名空间>/dialog/` 中的全部 `.txt` 脚本。`--data` 覆盖 `pack.dataDirectory`，相对路径按运行命令时的当前目录解析。诊断按 `文件:行:列: 级别: 消息` 输出；同一脚本 ID 出现在多个命名空间时报告 `文件: 级别: 消息` 形式的错误。存在错误时以非零状态退出。

脚本 ID 是文件相对 `<数据包目录>/<命名空间>/dialog/` 的路径去掉 `.txt`，子目录名保留在 ID 中，例如 `sub/foo.txt` 的 ID 是 `sub/foo`。跨文件引用按脚本 ID 解析：目标脚本在工作区内但对话不存在时报错误，目标脚本不在工作区内时输出警告。

### build

```bash
stc build [--assets <目录>] [--data <目录>] [工作区]
```

`--assets` 与 `--data` 分别覆盖 `pack.assetsDirectory` 与 `pack.dataDirectory`，相对路径按运行命令时的当前目录解析，`--watch` 监视覆盖后的目录。

在工作区下创建 `build/` 目录，生成两个压缩包：

- `build/assets.zip`：资源包，根目录包含 `assets/` 与生成的 `pack.mcmeta`，元数据取自 `pack.resourcepack`；
- `build/data.zip`：数据包，内容位于 `data/` 下，并附带生成的 `pack.mcmeta`，元数据取自 `pack.datapack`。

构建读取数据包目录下 `<命名空间>/animation/**/*.json`，把每个动画写到资源包的 `assets/<命名空间>/geckolib/animations/` 对应路径。`timeline` 中同一时刻的字符串数组以换行连接成一个字符串，服务端数据包中的动画文件保持原样。资源包已有同名动画，或者两个动画映射到同一名称时，构建失败并报告冲突。动画文件缺少 `animations` 对象或结构不合法时，构建失败。

写出数据包之前，构建读取数据包目录下 `<命名空间>/item/**/*.json` 的物品定义，改写配方与战利品表中的 `#<定义ID>` 引用，工作区源文件保持不变。物品定义字段不合法，配方或战利品表引用未知定义，或者引用出现在不支持的位置时，构建失败。改写规则见[自定义物品](./items.md)。`stc lint` 与 `stc fmt` 不执行这一步。

### 部署到游戏

```bash
stc build --world <存档目录> [工作区]
```

把两个包以目录形式部署到游戏目录，不生成压缩包。存档目录是 `<Minecraft根目录>/saves/<世界名>`，Minecraft 根目录由存档目录向上两级得到：

- `<存档目录>/datapacks/<工作区目录名>/`
- `<Minecraft根目录>/resourcepacks/<工作区目录名>/`

存档目录必须存在且是目录，其父目录名称必须是 `saves`，否则构建失败。`--world` 的相对路径按运行命令时的当前目录解析。

部署会替换目标目录的 `pack.mcmeta` 与 `assets/` 或 `data/`，保留目录里的其他文件。

### watch

```bash
stc build ... --watch
```

首次构建后继续运行，监视工作区的 `pack.mcmeta`、`stc.json`、`.stc/overrides.json`，以及资源包与数据包源目录（`--assets` 与 `--data` 覆盖后的位置），文件变化停止 200 毫秒后重新构建。配合游戏内 `/reload` 使用。

未传 `--world` 且配置了 `build.watch.outputWorldDir` 时，首次构建与后续每次重建都把两个包部署到该存档目录；命令行显式传入的 `--world` 优先。没有这个键时生成两个压缩包。

### 格式化

```bash
stc fmt [路径|-]
```

`stc fmt [路径]` 格式化一个文件，或者递归格式化目录下的全部 `.txt` 脚本。路径指向包含 `pack.mcmeta` 的工作区时，使用 `pack.dataDirectory` 指定的数据包目录；其他目录直接遍历，跳过名称以 `.` 开头的子目录，扩展名比较不区分大小写。省略路径时使用当前目录。被修改的文件输出 `formatted <路径>`，没有修改的文件不输出。

`stc fmt -` 从标准输入读取脚本，把格式化结果写到标准输出，不读写文件。

格式化只调整空白：

- 人物名称后的冒号前不留空格，冒号后保留一个空格；
- 条件右括号后保留一个空格；
- 每个分界线之前保留一个空行，紧邻分界线的连续注释与分界线归入同一段；
- 对白行与命令动作行之间保留一个空行，紧邻命令动作的注释随命令移动；
- 注释行的 `#` 后保留一个空格，行尾注释与代码之间保留一个空格；
- 去掉行首与行尾空白，换行统一为 LF，文件末尾保留一个换行。

脚本存在语法错误时，其余部分照常格式化。

### 日志

`stc` 把运行日志写到标准错误，`lint` 诊断与 `fmt` 结果写到标准输出。每行日志包含时间、级别、可选的来源与消息；构建成功时记录 `wrote <路径>`。

- `--log-theme auto|dark|light|none` 选择配色，缺省为 `auto`；`auto` 根据 `COLORFGBG` 判断终端背景深浅，无法判断时使用深色；
- `--color auto|always|never` 控制着色，缺省为 `auto`；`auto` 只在标准错误连接到终端且未设置 `NO_COLOR` 时着色，`always` 用于把输出交给渲染 ANSI 的界面；
- `--verbose` 或 `-v` 显示 `DEBUG` 级别消息，`stc build --watch` 用它查看每次触发重建的文件。

这些选项写在子命令前后都可以。

## 其他编辑器接入

语言服务器通过标准输入输出通信，执行 `stc lsp` 启动。服务器不限制客户端的语言标识，为 `data/<命名空间>/dialog/` 下的 `.txt` 注册独立语言标识即可。

语言服务器从文档所在目录向上查找 `stc.json` 确定工作区，找到后读取其中的 `pack.dataDirectory`；找不到时在文件路径中查找 `data/<命名空间>/dialog/` 并推断数据包目录。`stc lint` 与 `stc build` 直接使用传入的目录，不向上查找，并要求该目录中存在 `pack.mcmeta`。

Neovim 0.11 及以上版本：

```lua
vim.filetype.add({
  pattern = {
    [".*/data/[^/]+/dialog/.*%.txt"] = "storyteller-dialog",
  },
})

vim.lsp.config("storyteller_dialog", {
  cmd = { "/path/to/stc", "lsp" },
  filetypes = { "storyteller-dialog" },
})

vim.lsp.enable("storyteller_dialog")
```

JetBrains 编辑器通过 LSP4IJ 添加语言服务器，命令填写 `stc` 可执行文件的绝对路径，文件关联使用 `data/*/dialog/**/*.txt` 这样的通配模式。

## 语言服务器能力

### 语义高亮

| 元素 | 标记 |
| --- | --- |
| 整行注释与行尾注释 | comment |
| 条件圆括号、动作方括号、分界线连字符、人物名称后的冒号、选择器前的 `@`、内联命令前后的 `$`、颜色代码 | operator |
| 分界线后的对话名称、`goto` 与 `expect` 的对话引用 | type |
| 人物名称 | property |
| 对白正文、普通命令的参数、`goto` 的额外参数、脚本命令的取值、`repeatable` 之后的内容 | string |
| 脚本命令名称、`global` 与 `frame` 关键字、`return all` 的 `all` | keyword |
| `check` 后的条件表达式 | variable |
| 普通命令名称 | function |
| 选择器中的实体选择部分 | parameter |
| 状态键名、`set frame` 与 `get frame` 的键名 | property |
| `repeatable` | modifier |
| `wait` 的游戏刻数 | number |

条件表达式内部的高亮由编辑器处理：VS Code 扩展用内置 JavaScript 语法着色，其他编辑器只得到条件括号的标记。

### 诊断

覆盖 `DialogParser` 的全部语法错误，以及脚本加载与命令执行阶段能提前判定的问题：分界线命名（包括名称重复与等于脚本 ID）、条件与括号配对、命令动作与选择器格式、`return` 之后仍有命令、`wait` 的参数与位置限制、内联命令限制、`repeatable` 限制、脚本命令参数、`frame` 键名与 `intervalTicks` 取值、状态键名包含字母、数字与 `_`、`-`、`.`、`+` 之外的字符或是保留键、`goto` 与 `expect` 对当前脚本内对话的引用。

选择器诊断只检查类型字母与方括号是否配对，不校验选择器参数；参数错误在游戏加载脚本时才会暴露。内联命令不检查 `return` 之后的命令，内联命令中的流程命令单独报告。

### 跳转与重命名

在 `goto` 与 `expect` 的对话引用上转到定义，跳到目标脚本的分界线；引用脚本本身时跳到文件开头。引用其他脚本时，转到定义会遍历数据包目录下的全部命名空间；同一脚本 ID 出现在多个命名空间时返回全部位置。

在分界线名称或对话引用上重命名，同时修改定义与工作区内的全部引用；`脚本:对话` 引用里的脚本部分不参与重命名。新名称不能为空、不能包含空白或冒号，也不能与同一脚本中已有的对话重名。重命名只适用于子对话，默认对话的名称就是脚本 ID，改名需要重命名脚本文件。通过引用其他脚本的 `脚本:对话` 重命名时，目标脚本只能匹配到一个文件；同一脚本 ID 出现在多个命名空间时，这类重命名会被拒绝。

### 状态键查询

语言服务器提供 `storyteller.stateSymbols` 执行命令，供编辑器查询条件表达式可用的键。参数是当前脚本的 URI，返回 `player`、`global` 与 `frame` 三个数组，每项为 `{name, type}`。`player` 与 `global` 按名称排序；`frame` 固定为 `currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 六个变量，顺序固定。类型推断规则与 VS Code 扩展相同。

无法确定数据包目录时命令返回错误，也就是文件既不在含有 `stc.json` 的工作区中，路径里也没有 `data/<命名空间>/dialog/`。文件位于工作区中但不在对话目录时，命令仍返回工作区里的键。
