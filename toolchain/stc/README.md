# stc

Storyteller 的开发工具，提供对话脚本的语言服务器、工作区检查、格式化与打包命令。语言服务器通过标准输入输出与编辑器通信，功能包括语义高亮、语法检查、错误报告、转到定义与重命名；VS Code 扩展另外通过 `stc fmt` 提供文档格式化。

## 构建

```bash
cd toolchain/stc
go build -o stc .
```

产物是单个可执行文件。执行 `stc lsp` 启动语言服务器，通过标准输入输出通信。语言服务器从文档所在目录向上查找 `stc.json` 确定工作区；找不到时按标准目录布局推断数据包目录。

## 工作区结构

`stc` 以目录作为工作区，根目录下放置 `pack.json`；`stc.json` 与 `.stc/overrides.json` 可选；与它们平行的是资源包目录 `assets/` 和数据包目录 `data/`。两个源目录都可以用配置改到其他位置。

```
<工作区>/
├── pack.json
├── stc.json
├── .stc/
│   └── overrides.json
├── assets/
│   └── <命名空间>/
└── data/
    └── <命名空间>/
```

工作区的 `pack.json` 使用 `stc` 自己的结构。`pack.description` 由两个包共用，`pack.resourcepack` 与 `pack.datapack` 分别保存资源包与数据包的 `pack` 元数据；此外支持可选的 `features`、`filter`、`overlays`、`language` 顶层对象字段：

```json
{
  "pack": {
    "description": "Example pack",
    "resourcepack": {
      "min_format": [97, 1],
      "max_format": [97, 1]
    },
    "datapack": {
      "min_format": [121, 0],
      "max_format": [121, 0]
    }
  }
}
```

构建时，`pack.resourcepack` 与 `pack.datapack` 会各自与 `pack.description` 合并，写入生成的 `pack.mcmeta`；附加的顶层字段按目标类型选择性复制到对应的 `pack.mcmeta` 中（`language` 仅写入资源包，`features` 仅写入数据包，`filter` 与 `overlays` 同时写入两个包）。元数据的具体字段由 Minecraft 版本决定，`stc` 不解释这些字段。

`assets/` 按标准资源包结构组织，数据包目录按标准数据包结构组织。命令接受一个可选的工作区路径，省略时使用当前目录。

`stc build` 接受 `--assets <目录>` 与 `--data <目录>`，`stc lint` 接受 `--data <目录>`，覆盖资源包与数据包源目录，供其他工具在不修改工作区配置的情况下指定自己的目录。相对路径按运行命令时的工作目录解析；`--assets` 优先于 `pack.assetsDirectory`，`--data` 优先于 `pack.dataDirectory`。

## 配置

`stc.json` 存放工作区共享配置，`.stc/overrides.json` 存放只在本机生效的覆盖。两个文件都可省略。读取时先解析 `stc.json`，再用 `overrides.json` 的同名键覆盖。`.stc/` 只存放本机配置，不应纳入版本控制。

配置使用带点号的扁平键名，不嵌套对象。`pack.assetsDirectory`、`pack.dataDirectory` 与 `build.watch.outputWorldDir` 的值必须是字符串，`editor.lintCondition` 的值必须是布尔值；`null` 与错误的类型会让读取该键的工具报错；路径为空或 JSON 无效同样报错；未知键忽略。相对路径按工作区根目录解析，绝对路径保持不变。

| 键 | 缺省值 | 作用 |
| --- | --- | --- |
| `pack.assetsDirectory` | `assets` | 资源包源目录，`build` 与 `--watch` 使用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `pack.dataDirectory` | `data` | 数据包源目录，`lint`、`build` 与语言服务器共用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `build.watch.outputWorldDir` | 空 | `stc build --watch` 未传 `--world` 时使用的存档目录。只在 `--watch` 下生效。 |
| `editor.lintCondition` | `true` | VS Code 扩展是否对条件表达式执行 JavaScript 语法检查与诊断。关闭后补全与悬停仍然可用。 |

VS Code 设置 `storyteller.editor.lintCondition` 可以覆盖 `editor.lintCondition`：工作区文件夹值优先于工作区值，工作区值优先于项目配置，项目配置优先于用户设置。

存档目录因机器而异，`build.watch.outputWorldDir` 通常写在 `.stc/overrides.json` 中：

```json
{
  "build.watch.outputWorldDir": "../run/saves/New World"
}
```

`stc lint [--data <目录>] [workspace]` 检查数据包目录下 `<命名空间>/dialog/` 中的全部 `.txt` 脚本，按 `文件:行:列: 级别: 消息` 输出诊断，存在错误时以非零状态退出。跨文件引用按脚本 ID 解析：目标脚本在工作区内但对话不存在时报错，目标脚本不在工作区内时输出警告。

`stc build [--assets <目录>] [--data <目录>] [workspace]` 在工作区下创建 `build/` 目录，生成两个压缩包：

- `build/assets.zip`：资源包，根目录包含 `assets/` 的内容与生成的 `pack.mcmeta`，元数据取自 `pack.resourcepack`。
- `build/data.zip`：数据包，根目录包含数据包目录的内容，放在 `data/` 下，并附带生成的 `pack.mcmeta`，元数据取自 `pack.datapack`。

`stc build --world <存档目录> [workspace]` 把两个包以目录形式部署到游戏目录，此时不生成压缩包。存档目录是 `<Minecraft 根目录>/saves/<世界名称>`，Minecraft 根目录由它的位置反推，父目录名称必须是 `saves`：

- `<Minecraft 根目录>/resourcepacks/<工作区目录名>/`：资源包。
- `<存档目录>/datapacks/<工作区目录名>/`：数据包。

`--world` 的相对路径按运行命令时的工作目录解析。部署会替换目标目录中的 `pack.mcmeta` 与对应的 `assets/` 或 `data/` 目录，保留目录里的其他文件。

`stc build --watch` 在首次构建后继续运行，监视工作区的 `pack.json`、`stc.json`、`.stc/overrides.json` 与资源包、数据包源目录（`--assets` 与 `--data` 覆盖后的位置），文件变化停止 200 毫秒后重新构建。未传 `--world` 且配置了 `build.watch.outputWorldDir` 时，首次构建与后续重建都会部署到该存档目录；没有这个键时生成压缩包。命令行显式传入的 `--world` 始终优先。

## 数据包处理管道

`stc build` 在写出数据包之前把源目录加载为虚拟包，按顺序执行 pass。pass 可以读取、改写、新增与删除文件；没有改写的文件按原始字节写出，源目录本身不会被修改。

当前唯一的 pass 是物品引用改写：

- 读取 `data/<命名空间>/item/**/*.json` 中的物品定义。
- 配方原料里的 `#<定义ID>` 改写为 Fabric 的 `fabric:custom_data` 原料；一个原料的备选数组改写为 `fabric:any`。
- 配方 `result` 与 `minecraft:brewing` 的 `output` 展开为定义里的 `base` 物品 ID 加完整组件。
- 战利品表 `minecraft:item` 的 `name` 命中定义时改为 `base`，并在 `modifier` 最前面插入 `minecraft:set_components`；`minecraft:tag` 的单字符串 `items` 转换为物品条目。
- 产出引用未知定义、JSON 结构不合法、定义字段不合法或定义引用出现在不支持的位置时，构建失败并输出文件路径。
- 改写后的文件使用两空格缩进，键按字母序输出；没有改写的文件保持原始字节。

例如配方：

```json
{
  "type": "minecraft:crafting_shapeless",
  "ingredients": ["#mypack:quest_note", "minecraft:ink_sac"],
  "result": "#mypack:quest_note"
}
```

构建后可以用下面的命令查看展开结果：

```bash
unzip -p build/data.zip data/mypack/recipe/quest_note.json
```

展开后的原料是 `fabric:custom_data`，按 `base` 与 `custom_data` 里的 `storyteller:item` 标记匹配；产出是 `minecraft:paper` 加上定义里的组件、`item_model` 与标记。`stc lint` 与 `stc fmt` 不执行数据包处理管道。

## 日志

`stc` 把运行日志写到标准错误，诊断与格式化结果仍写到标准输出，方便编辑器与脚本解析。

- 每行由时间、级别、来源与消息组成，例如 `12:00:00  INFO   watch  build finished`。
- `--log-theme auto|dark|light|none` 选择配色，缺省 `auto`；`auto` 根据 `COLORFGBG` 推断终端背景深浅，无法推断时使用深色配色。
- `--color auto|always|never` 控制是否着色，缺省 `auto`，只在标准错误连接到终端时输出 ANSI 颜色；`always` 用于把输出转交给渲染 ANSI 的界面，例如 VS Code 任务终端。
- `NO_COLOR` 环境变量在 `--color auto` 下关闭颜色。
- `--verbose` 显示 `DEBUG` 级别消息。`stc build --watch` 用它查看每个触发重建的文件。

这些选项是全局选项，写在子命令前后都可以。VS Code 扩展启动的 `stc build --watch` 任务按编辑器当前主题传入 `--log-theme`，并使用 `--color always` 让任务终端显示颜色。

## 格式化

`stc fmt [path]` 格式化一个文件，或者递归格式化目录下的全部 `.txt` 脚本。路径指向包含 `pack.json` 的工作区时，使用 `pack.dataDirectory` 指定的数据包目录；其他目录直接遍历。省略路径时使用当前目录。被修改的文件输出 `formatted <路径>`，没有修改的文件不输出。

`stc fmt -` 从标准输入读取脚本文本，把格式化结果写到标准输出，不读写文件。VS Code 扩展使用这种方式格式化当前文档，未保存的修改同样会被格式化。

格式化保留正文与命令的原始内容，只调整空白：

- 人物名称后的 `:` 前不留空格，后面保留一个空格。
- 条件右括号后保留一个空格。
- 每个分界线之前保留一个空行；紧邻分界线的注释与分界线归入同一段。
- 对白行与命令动作行之间保留一个空行；紧邻命令动作的注释随命令一起移动。
- 注释行的 `#` 后保留一个空格；行尾注释与代码之间保留一个空格。
- 去掉行首与行尾空白，换行统一为 LF，文件末尾保留一个换行。

脚本存在语法错误时照常格式化其他部分，不会因为无法完整解析而中止。

## 编辑器接入

服务器不限制客户端发出的语言标识，只要编辑器把对话脚本交给这个服务器即可。推荐为数据包目录下 `<命名空间>/dialog/` 中的 `.txt` 文件注册一个独立语言标识。

Neovim 0.11 及以上版本的配置示例：

```lua
vim.filetype.add({
  pattern = {
    [".*/data/[^/]+/dialog/.*%.txt"] = "storyteller-dialog",
  },
})

vim.lsp.config("storyteller_dialog", {
  cmd = { "/path/to/stc", "lsp" },
  filetypes = { "storyteller-dialog" },
  root_markers = { "stc.json" },
})

vim.lsp.enable("storyteller_dialog")
```

JetBrains 编辑器可以通过 LSP4IJ 添加语言服务器，命令填写可执行文件的绝对路径，文件关联使用 `data/*/dialog/**/*.txt` 这样的通配模式。

VS Code 可以使用仓库里的 `toolchain/vscode-ext` 扩展；仓库根目录的 `.vscode` 已经配置好启动方式，打开仓库根目录后按 F5，新窗口会打开 `testpack/`。扩展通过 `storyteller.stcPath` 设置或 `PATH` 查找 `stc`，文档格式化通过同一个可执行文件的 `stc fmt -` 完成。条件表达式的 JavaScript 诊断由 `editor.lintCondition` 或 VS Code 设置 `storyteller.editor.lintCondition` 控制，缺省开启。扩展按标准目录布局注册 `data/*/dialog/*.txt`；`pack.dataDirectory` 指向其他目录时，需要在编辑器里手动把这些文件关联到 `storyteller-dialog` 语言。条件表达式内部的语法高亮由扩展贡献的 TextMate 语法包含内置 JavaScript 语法完成，补全、悬停与 JavaScript 诊断由 VS Code 内置的 TypeScript 语言服务提供。扩展把条件放进带 `// @ts-check` 与 JSDoc 类型声明的虚拟 JavaScript 文件，TypeScript 专属的断言与类型标注会作为语法错误报告；状态键来自 `storyteller.stateSymbols` 命令读取的项目里 `set`、`add`、`sub`、`del` 命令。该命令同时返回六个只读 frame 变量：`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick`。全局键既作为 `global` 对象的属性提供，也作为顶层标识符提供，玩家同名键优先。

## 高亮

服务器通过语义标记提供高亮，覆盖以下元素：

| 元素 | 标记类型 |
| --- | --- |
| 整行注释与行尾注释 | comment |
| 条件括号、动作方括号、分隔符、颜色代码 | operator |
| 分界线后的对话名称 | type |
| 人物名称 | property |
| 对白正文 | string |
| 脚本命令名称 | keyword |
| 普通命令名称 | function |
| 选择器中的实体选择部分 | parameter |
| 状态键名 | property |
| `repeatable` | modifier |
| `wait` 的游戏刻数 | number |

条件表达式内部不再由语言服务器提供语义标记。VS Code 扩展使用内置的 JavaScript 语法为括号内的内容着色；其他编辑器只会得到条件括号的 operator 标记。

## 跳转

在 `goto` 与 `expect` 的对话引用上使用转到定义，会跳转到目标脚本的分界线。引用脚本本身时跳到对应文件开头。目标脚本从工作区数据包目录的各命名空间中查找，同一脚本 ID 出现在多个命名空间时返回全部位置。语言服务器从文档所在目录向上查找 `stc.json` 确定工作区；找不到时按 `data/<命名空间>/dialog` 推断数据包目录。

## 重命名

在分界线名称或 `goto`、`expect` 的对话引用上使用重命名，会同时修改定义与工作区内的全部引用。`script:dialog` 引用中的脚本 ID 部分不参与重命名。重命名只适用于子对话；默认对话的名称就是脚本 ID，改名需要重命名脚本文件。新名称不能为空、不能包含空白或冒号，也不能与同一脚本中已有的对话重名。

## 状态键查询

VS Code 扩展通过 `workspace/executeCommand` 调用 `storyteller.stateSymbols`，参数是当前脚本的 URI。服务器从该脚本所在工作区的数据包目录遍历全部命名空间，收集所有 `set [global] 键名 值`、`add`、`sub`、`del` 命令及其 `state` 形式的目标，按脚本出现顺序合并后返回：

```json
{
  "player": [
    { "name": "score", "type": "number" },
    { "name": "visited", "type": "boolean" },
    { "name": "label", "type": "string" },
    { "name": "mixed", "type": "any" }
  ],
  "global": [
    { "name": "chapter", "type": "number" }
  ]
}
```

类型按运行时 `set` 的取值规则推断：先去掉首尾空白与成对的单引号或双引号，`true`、`false` 为布尔类型，整数与小数都写成 `number`，其余文本为字符串类型。同一键出现整数与小数时仍为 `number`；出现不同种类时使用 `any`。只被 `add`、`sub`、`del` 使用、从未被 `set` 的键也使用 `any`；`get` 与 `size` 不贡献键名。扩展把玩家键声明为条件作用域内的变量，把全局键声明为 `global` 对象的属性，悬停与补全详情会显示推断出的类型。命令读取已打开文档的内容，未保存的修改同样会被收集。

## 检查

诊断覆盖 `DialogParser` 的全部语法错误，以及脚本加载与命令执行阶段能提前判定的问题：

- 分界线缺少名称、名称包含空白或冒号、名称与脚本名称或其他子对话重复
- 条件缺少右括号、条件为空、条件后没有动作
- 命令动作缺少右括号、命令序列中有空命令、选择器格式错误、方括号后出现多余内容
- `wait` 的游戏刻数格式错误，点击命令中出现 `wait`
- 内联命令缺少结束符、内联命令为空、内联命令中出现流程命令
- 人物名称为空
- `repeatable` 出现在独立命令动作中，或者作为点击命令的第一条命令却没有后续命令
- 脚本命令参数不完整或多余，状态键名包含非法字符或是保留键
- `goto` 与 `expect` 引用了当前脚本中不存在的对话

语言服务器只处理当前文档，带脚本名的跨文件引用不做检查；`stc lint` 会检查工作区内的引用。
