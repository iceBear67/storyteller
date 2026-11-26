# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this directory.

## 目录

- `stc/`：Go 编写的 `stc` 命令行工具，提供对话脚本的语言服务器、语法检查、格式化与打包。
- `vscode-ext/`：VS Code 扩展，注册 `storyteller-dialog` 语言，提供高亮、诊断、转到定义、重命名、条件表达式 JavaScript 支持、文档格式化与 `stc: build --watch` 任务。

命令行与编辑器的完整用法分别见 `stc/README.md` 与 `vscode-ext/README.md`。

## 构建与测试

`stc`：

```bash
cd stc
go build -o stc .
go test ./...
```

VS Code 扩展：

```bash
cd vscode-ext
npm install
npm run check
npm test
```

构建 `stc/stc` 后，从仓库根目录以 `testpack/` 为工作区运行监听构建：

```bash
cd toolchain/stc
go build -o stc .
cd ../..
toolchain/stc/stc build --watch testpack
```

存档目录由 `testpack/.stc/overrides.json` 中的 `build.watch.outputWorldDir` 提供。

当前环境的测试工作区是仓库根目录的 `testpack/`，该目录不纳入版本控制，里面有用于 lint、build 与 watch 的示例项目。

## stc

`stc` 的源码在 `stc/`。语言服务器支持语义高亮、诊断、转到定义与重命名；它从文档所在目录向上查找 `stc.json` 确定工作区，找不到时按 `data/<命名空间>/dialog` 推断数据包目录。

工作区根目录可放置 `stc.json` 与 `.stc/overrides.json`，两个文件都使用带点号的扁平键名；先读取 `stc.json`，再用 `overrides.json` 覆盖同名键。`.stc/` 只存放本机配置，不应纳入版本控制。`pack.assetsDirectory`、`pack.dataDirectory` 与 `build.watch.outputWorldDir` 的值是字符串，`editor.lintCondition` 的值是布尔值；类型错误会让读取该键的工具报错，未知键忽略。三个字符串键的相对路径按工作区根目录解析，绝对路径保持不变，空值会被拒绝；两个文件的顶层必须是 JSON 对象。

| 键 | 缺省值 | 作用 |
| --- | --- | --- |
| `pack.assetsDirectory` | `assets` | 资源包源目录，`build` 与 `--watch` 使用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `pack.dataDirectory` | `data` | 数据包源目录，`lint`、`build`、`fmt` 与语言服务器共用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `build.watch.outputWorldDir` | 空 | `stc build --watch` 未传 `--world` 时的默认存档目录。 |
| `editor.lintCondition` | `true` | VS Code 扩展是否对条件表达式执行 JavaScript 诊断。 |

命令：

- `stc lsp`：通过标准输入输出运行语言服务器。
- `stc lint [--data <目录>] [workspace]`：工作区目录必须包含 `pack.json`，其中 `pack.description`、`pack.resourcepack` 与 `pack.datapack` 必须存在，后两者是非空对象；随后检查数据包目录下全部 `<命名空间>/dialog/` 中的 `.txt` 脚本，并解析 `goto`、`expect` 的跨文件引用。同一脚本 ID 出现在多个命名空间时，报告重复脚本 ID 错误。
- `stc build [--assets <目录>] [--data <目录>] [workspace]`：读取工作区 `pack.json`，生成 `build/assets.zip` 与 `build/data.zip`。写出数据包之前执行数据包处理管道。`pack.description` 由两个包共用，`pack.resourcepack` 与 `pack.datapack` 分别写入资源包与数据包的 `pack.mcmeta`；三者都是必需字段，`pack.resourcepack` 与 `pack.datapack` 必须是非空对象。可选顶层对象字段按目标类型选择性复制到生成的 `pack.mcmeta`：`language` 仅写入资源包，`features` 仅写入数据包，`filter` 与 `overlays` 同时写入两个包。`--assets` 与 `--data` 覆盖源目录，相对当前目录解析，分别优先于 `pack.assetsDirectory` 与 `pack.dataDirectory`；`--watch` 监视覆盖后的目录。资源包源目录与数据包源目录都必须存在且是目录，否则构建失败。
- `stc build --world <存档目录> [workspace]`：把两个包以目录形式部署到存档的 `datapacks/<工作区目录名>/` 与 `<Minecraft 根目录>/resourcepacks/<工作区目录名>/`。存档目录是 `<Minecraft 根目录>/saves/<世界名称>`，Minecraft 根目录由它的位置反推；存档目录必须存在，父目录名称必须是 `saves`，相对路径按当前工作目录解析。部署会先删除目标目录中的 `pack.mcmeta` 与对应的 `assets/` 或 `data/` 子目录，目录里的其他文件保留。
- `stc build --watch`：在首次构建后继续运行，文件变化后重新构建。未传 `--world` 时读取 `build.watch.outputWorldDir`，没有这个键时继续生成压缩包。它监视工作区的 `pack.json`、`stc.json`、`.stc/overrides.json` 以及解析后的资源包与数据包目录，文件变化后等待 200 毫秒再重建；每次重建重新读取配置，重建失败只写日志，监听继续运行。
- `stc fmt [path]`：格式化文件或目录下的 `.txt` 脚本。目标目录包含 `pack.json` 时按工作区读取，使用 `pack.dataDirectory` 作为格式化目录；`pack.json` 无法解析、缺少 `pack.description`、`pack.resourcepack`、`pack.datapack`，或后两者为空对象时，格式化直接失败。目录没有 `pack.json` 时直接格式化该目录。
- `stc fmt -`：从标准输入读取并输出格式化结果，VS Code 扩展通过它注册文档格式化。

`stc` 的运行日志经 `internal/logging` 写到标准错误，每行包含时间、级别与消息，构建与监听的日志在级别后还带名称；全局选项 `--log-theme`、`--color` 与 `--verbose` 分别控制配色、着色与调试消息，`lint` 诊断与 `fmt` 结果保持写标准输出。

## 数据包处理管道

`stc build` 在写出数据包之前把源目录加载为 `internal/datapack` 的虚拟包，并按顺序执行 pass。`datapack.Pack` 记录源目录文件、pass 的改写、新增与删除；`Paths` 返回最终文件集合，`Read` 按需读取磁盘内容或内存中的改写结果。写入阶段逐个文件写出，没有改写的文件保持原始字节。来自源目录的文件按源文件的模式设置权限，pass 新增的文件使用 0644 权限。压缩包写入源目录文件的修改时间，pass 新增的文件记录构建时刻；目录部署的修改时间都是写入时刻。

pass 实现 `datapack.Pass`，`Apply` 接收 `*datapack.Pack`，可以读取、改写、新增与删除文件。`datapack.NewPipeline` 按构造顺序执行 pass，错误信息带 pass 名称。

当前唯一的 pass 是 `internal/itemrewrite`：

- 读取 `data/<命名空间>/item/**/*.json` 中的物品定义，校验字段与组件键。
- 改写 `data/<命名空间>/recipe/**/*.json` 与 `data/<命名空间>/loot_table/**/*.json`。
- 配方原料的 `#<定义ID>` 改写为 Fabric 的 `fabric:custom_data` 原料；备选数组改写为 `fabric:any`。
- 配方 `result` 与 `minecraft:brewing` 的 `output` 展开为 `base` 物品 ID 加完整组件。
- 战利品表 `minecraft:item` 的 `name` 命中定义时改为 `base`，并在 `modifier` 最前面插入 `minecraft:set_components`；`minecraft:tag` 的单字符串 `items` 以 `#<定义ID>` 命中物品定义时，条目改为 `minecraft:item` 并插入组件补丁，其他字符串保持不变。
- 配方产出、战利品表物品条目引用未知定义，JSON 结构不合法，定义字段不合法，或定义引用出现在不支持的位置时，构建失败并输出文件路径与字段位置。
- 改写后的文件使用两空格缩进，键按字母序输出，文件末尾保留换行；没有改写的文件按原始字节复制。
- `--watch` 每次重建都会重新加载定义并重新执行 pass。

`stc build` 在数据包处理管道之后导出动画：读取数据包 `data/<命名空间>/animation/**/*.json`，把每个 clip 的 `timeline` 中字符串数组形式的事件用换行拼成一个字符串，写入资源包 `assets/<命名空间>/geckolib/animations/` 下的对应路径；原始动画文件仍然写入数据包。资源包已有同名动画、动画 JSON 不合法、缺少 `animations` 对象或 `timeline` 指令格式不正确时，构建失败。

`stc lint` 与 `stc fmt` 不执行数据包处理管道。

## VS Code 扩展

扩展在 `vscode-ext/`，按以下顺序定位 `stc`：若设置了 `storyteller.stcPath` 则按配置解析；留空时先查找系统 `PATH`，未找到则检查扩展全局存储目录（`globalStorageUri/toolchain/`）中已安装的受管二进制；仍缺失且 `storyteller.autoDownloadStc`（默认 `true`）开启时，自动从 `iceBear67/storyteller` 的 GitHub Releases 下载对应平台的 `stc` 二进制并校验 `checksums.txt` 的 SHA-256 后安装。命令 `storyteller.downloadStc` 可手动下载或更新受管二进制；`storyteller.stcPath` 变化或受管二进制更新后自动重启语言服务器。

`.github/workflows/publish-toolchain.yml` 在推送 `toolchain-v*` 标签时运行 `stc` 测试与 6 平台交叉编译（`linux`/`darwin`/`windows` × `amd64`/`arm64`）、扩展检查测试与 `.vsix` 打包，生成 `checksums.txt` 并发布到 GitHub Releases（配置 `VSCE_PAT` / `OVSX_PAT` 时同步发布到 VS Code Marketplace / Open VSX）。

扩展向 VS Code 任务系统注册 `storyteller.watch` 任务，在工作区文件夹中运行 `stc build --watch`；`build.watch.outputWorldDir` 未配置时弹出警告通知，通知中的 `Select World` 动作调用世界选择命令。世界选择命令从 Storyteller 调试广播中选择本地世界，只列出最近 10 秒内收到的广播，按接收时间倒序排列；没有可用广播时提示开启 `/st debug`。选中的相对路径写入该工作区的 `.stc/overrides.json`。

条件表达式内部的语法高亮由扩展贡献的 TextMate 语法包含内置 JavaScript 语法完成，语言服务器只标记条件括号。条件表达式的补全、悬停与 JavaScript 诊断由 VS Code 内置的 TypeScript 语言服务处理：扩展把脚本转换成带 JSDoc 类型声明的虚拟 JavaScript 文档，`lintCondition` 开启时首行为 `// @ts-check`，关闭时为 `// @ts-nocheck`，并通过 `workspace/executeCommand` 调用 `storyteller.stateSymbols` 取得状态键。条件按 JavaScript 解析，TypeScript 专属的断言、类型标注等写法会作为语法错误报告。状态键来自工作区全部 `set [global] 键名 值`、`add`、`sub`、`del` 命令及其 `state` 形式，只按是否出现收集，不分析先后顺序与分支。类型按运行时取值规则推断：布尔、整数、小数、字符串；整数与小数都写成 TypeScript 的 `number`，同一键出现不同种类或只被 `add`、`sub`、`del` 使用时使用 `any`；`get` 与 `size` 不贡献键名。全局键既作为 `global` 对象的属性声明，也作为顶层变量声明，玩家同名键优先。`storyteller.stateSymbols` 另外返回六个固定的 frame 变量：`currentScriptId`、`currentDialogId`、`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick`，扩展把它们声明为 `string | undefined` 或 `number | undefined`。

`editor.lintCondition` 控制 VS Code 扩展对条件表达式的 JavaScript 诊断，缺省为 `true`。VS Code 设置 `storyteller.editor.lintCondition` 的优先级从高到低为工作区文件夹值、工作区值、项目配置、用户值、缺省值；项目配置没有这个键时用户值才会生效。扩展按同样的查找与合并规则读取项目配置。关闭诊断后补全与悬停仍然可用。
