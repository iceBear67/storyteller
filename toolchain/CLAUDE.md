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

仓库根目录的 `Makefile` 提供 `watch` 目标，构建 `stc/stc` 后以 `testpack/` 为工作区运行 `stc build --watch`；存档目录由 `testpack/.stc/overrides.json` 中的 `build.watch.outputWorldDir` 提供。

当前环境的测试工作区是仓库根目录的 `testpack/`，该目录不纳入版本控制，里面有用于 lint、build 与 watch 的示例项目。

## stc

`stc` 的源码在 `stc/`。语言服务器支持语义高亮、诊断、转到定义与重命名；它从文档所在目录向上查找 `stc.json` 确定工作区，找不到时按 `data/<命名空间>/dialog` 推断数据包目录。

工作区根目录可放置 `stc.json` 与 `.stc/overrides.json`，两个文件都使用带点号的扁平键名；先读取 `stc.json`，再用 `overrides.json` 覆盖同名键。`.stc/` 只存放本机配置，不应纳入版本控制。`pack.dataDirectory` 与 `build.watch.outputWorldDir` 的值是字符串，`editor.lintCondition` 与 `editor.scriptCompletion` 的值是布尔值；类型错误会让读取该键的工具报错，未知键忽略。

| 键 | 缺省值 | 作用 |
| --- | --- | --- |
| `pack.dataDirectory` | `data` | 数据包源目录，`lint`、`build` 与语言服务器共用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `build.watch.outputWorldDir` | 空 | `stc build --watch` 未传 `--world` 时的默认存档目录。 |
| `editor.lintCondition` | `true` | VS Code 扩展是否对条件表达式执行 JavaScript 诊断。 |
| `editor.scriptCompletion` | `true` | VS Code 扩展是否在脚本函数的 `state` 与 `globalState` 上补全状态键。 |

命令：

- `stc lsp`：通过标准输入输出运行语言服务器。
- `stc lint [workspace]`：检查数据包目录下全部 `<命名空间>/dialog/` 中的 `.txt` 脚本，并解析 `goto`、`expect` 的跨文件引用。
- `stc build [workspace]`：读取工作区 `pack.mcmeta`，生成 `build/assets.zip` 与 `build/data.zip`。`pack.description` 由两个包共用，`pack.resourcepack` 与 `pack.datapack` 分别写入资源包与数据包的元数据。
- `stc build --world <存档目录> [workspace]`：把两个包以目录形式部署到存档的 `datapacks/` 与 `resourcepacks/`。存档目录是 `<Minecraft 根目录>/saves/<世界名称>`，Minecraft 根目录由它的位置反推。
- `stc build --watch`：在首次构建后继续运行，文件变化后重新构建。未传 `--world` 时读取 `build.watch.outputWorldDir`，没有这个键时继续生成压缩包。
- `stc fmt [path]`：格式化文件或目录下的 `.txt` 脚本，路径指向工作区时使用 `pack.dataDirectory`。
- `stc fmt -`：从标准输入读取并输出格式化结果，VS Code 扩展通过它注册文档格式化。

`stc` 的运行日志经 `internal/logging` 写到标准错误，每行包含时间、级别、来源与消息；全局选项 `--log-theme`、`--color` 与 `--verbose` 分别控制配色、着色与调试消息，`lint` 诊断与 `fmt` 结果保持写标准输出。

## VS Code 扩展

扩展在 `vscode-ext/`，通过设置 `storyteller.stcPath` 或 `PATH` 查找 `stc`，设置变化后自动重启语言服务器。

扩展向 VS Code 任务系统注册 `storyteller.watch` 任务，在工作区文件夹中运行 `stc build --watch`；`build.watch.outputWorldDir` 未配置时弹出警告通知，通知中的 `Select World` 动作调用世界选择命令。世界选择命令从 Storyteller 调试广播中选择本地世界，并把相对路径写入该工作区的 `.stc/overrides.json`。

条件表达式内部的语法高亮由扩展贡献的 TextMate 语法包含内置 JavaScript 语法完成，语言服务器只标记条件括号。条件表达式的补全、悬停与 JavaScript 诊断由 VS Code 内置的 TypeScript 语言服务处理：扩展把脚本转换成带 `// @ts-check` 与 JSDoc 类型声明的虚拟 JavaScript 文档，并通过 `workspace/executeCommand` 调用 `storyteller.stateSymbols` 取得状态键。条件按 JavaScript 解析，TypeScript 专属的断言、类型标注等写法会作为语法错误报告。状态键来自工作区全部 `update [global] 键名 值` 与 `delete [global] 键名` 命令，只按是否出现收集，不分析先后顺序与分支。类型按运行时取值规则推断：布尔、整数、小数、字符串；整数与小数都写成 TypeScript 的 `number`，同一键出现不同种类或只被 `delete` 时使用 `any`。

`data/*/scripts/` 下的 `.js` 文件在 `state.` 或 `globalState.` 之后补全同一个状态符号表的玩家键与全局键，也支持 `state["` 与 `globalState['` 形式的方括号访问。符号表通过 `storyteller.stateSymbols` 取得，扩展按文档缓存结果，`data/*/dialog/` 下的 `.txt` 文件变化时清空缓存。语言服务器从 `data/<命名空间>/scripts/` 路径推断数据包目录，因此脚本文件也能作为 `storyteller.stateSymbols` 的查询起点。

`editor.scriptCompletion` 控制这项补全，缺省为 `true`。VS Code 设置 `storyteller.editor.scriptCompletion` 的优先级从高到低为工作区文件夹值、工作区值、项目配置、用户值、缺省值；扩展按与 `editor.lintCondition` 相同的方式读取项目配置。设置在每个补全请求时读取，修改后立即生效。

`editor.lintCondition` 控制 VS Code 扩展对条件表达式的 JavaScript 诊断，缺省为 `true`。VS Code 设置 `storyteller.editor.lintCondition` 的优先级从高到低为工作区文件夹值、工作区值、项目配置、用户值、缺省值；项目配置没有这个键时用户值才会生效。扩展按同样的查找与合并规则读取项目配置。关闭诊断后补全与悬停仍然可用。
