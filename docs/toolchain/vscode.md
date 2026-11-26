# VS Code 扩展

Storyteller VS Code 扩展为对话脚本提供开箱即用的 IDE 体验，并把 `stc` 的语言服务、格式化与监听构建无缝集成到编辑器中。

## 安装与 `stc` 管理

在 VS Code 扩展市场安装 **Storyteller** 扩展后即可使用：

- **自动识别**：自动将 `data/*/dialog/*.txt` 识别为 `storyteller-dialog` 语言。
- **`stc` 查找与自动管理**：
  - 当设置 `storyteller.stcPath` 留空时，扩展依次从系统 `PATH`、扩展全局存储目录的受管二进制查找 `stc`；若均不存在且 `storyteller.autoDownloadStc`（默认 `true`）开启，会自动从 GitHub Releases 下载对应平台的 `stc` 二进制并校验 `checksums.txt` 中的 SHA-256 摘要后安装；
  - 可在命令面板运行 **`Storyteller: Download / Update stc Toolchain`** 手动下载或更新受管二进制；
  - 若需要指定自定义二进制路径，可在设置中填写 `storyteller.stcPath`（含路径分隔符的相对路径按首个工作区文件夹解析）；
  - 修改 `storyteller.stcPath` 或更新受管二进制后，扩展会自动重启语言服务器。

## 核心编辑功能

- **高亮与实时诊断**：由扩展内嵌的 TextMate 语法（负责条件括号内的 JS 高亮）与 `stc lsp` 语义高亮共同驱动；保存前即可看到语法错误、重名脚本 ID 与无效对话引用提示。
- **转到定义与重命名**：在 `goto`、`expect` 的对话引用上按 `F12` 跳转到目标段落，按 `F2` 一键重命名子对话及其所有跨文件引用（默认对话直接重命名 `.txt` 文件）。
- **文档格式化**：通过 `stc fmt -` 注册为 `storyteller-dialog` 的默认格式化器，支持 `Shift+Alt+F` 或开启保存时自动格式化。

## 监听构建与存档自动发现

### `storyteller.watch` 构建任务

扩展向 VS Code 任务系统自动注册了 `storyteller.watch` 任务，在当前工作区执行 `stc build --watch`：

1. 按 `Ctrl+Shift+P`（macOS 为 `Cmd+Shift+P`）运行 `Tasks: Run Task` → `storyteller.watch`；
2. 如果尚未配置 `build.watch.outputWorldDir`，扩展会弹出提示通知并提供 **`Select World`** 按钮，直接触发世界选择命令。

### `Storyteller: Select Minecraft World`

该命令监听游戏端开启 `/st debug`（且 `config/storyteller.json` 中 `announceWorld: true`）后发出的本机回环广播：

- 只列出**最近 10 秒内**收到的世界广播，按接收时间倒序排列；
- 若未检测到任何广播，会提示你在游戏内开启 `/st debug`；
- 选中目标存档后，自动把相对路径写入当前工作区的 `.stc/overrides.json`（键名 `build.watch.outputWorldDir`）。

## 条件表达式的 JavaScript 智能提示与诊断

对于动作行开头的条件表达式 `(expr)`，扩展会将其实时映射为带 JSDoc 类型声明的虚拟 JavaScript 文档，交给 VS Code 内置的 TypeScript 语言服务提供**代码补全、悬停类型提示与错误诊断**：

### 状态符号自动收集规则

扩展通过 `storyteller.stateSymbols` 向 `stc lsp` 查询整个工作区出现过的状态键：

| 来源 | 是否收集 | 推断类型规则 |
| --- | --- | --- |
| `set [global] <键> <值>`（含 `state set`） | **是** | 布尔 → `boolean`，整数/小数 → `number`，其余 → `string`；同一键出现多种类型则合并为 `any` |
| `add` / `sub` / `del`（含 `state` 形式） | **是** | 若该键仅通过这些命令出现（无 `set`），推断为 `any` |
| `get` / `size` | **否** | 不单独贡献状态键名 |
| 仅在 `.mjs` 脚本函数中写入的键 | **否** | 静态扫描仅覆盖对话脚本 |
| 全局键 | **是** | 同时声明在顶层变量与 `global` 对象属性上（同名时玩家键优先） |
| 6 个内置 Frame 变量 | **固定提供** | `currentScriptId`、`currentDialogId` 为 `string \| undefined`；`actionIndex`、`actionTicks`、`sessionIntervalTicks`、`sessionNextActionTick` 为 `number \| undefined` |

### 适用范围与注意事项

- 仅作用于动作行开头的 **`(expr)`**（`check` 与原版选择器 `st_predicate` 不启用虚拟文档诊断）；
- 按标准 JavaScript 解析，不要在条件中写 TypeScript 专属语法（如类型断言 `as number`），否则会报语法错误；
- 符号收集不分析分支执行顺序，仅按是否出现汇总。

### 开关条件诊断：`editor.lintCondition`

当你在 `.mjs` 脚本函数中动态写入了大量状态键、希望暂时关闭未声明变量红线但保留补全与悬停提示时，可以关闭条件诊断（关闭后补全与悬停仍可用）。

设置 `storyteller.editor.lintCondition` / 配置 `editor.lintCondition` 按以下优先级从高到低生效：

1. VS Code 工作区文件夹设置（Workspace Folder）
2. VS Code 工作区设置（Workspace）
3. 项目配置文件（`stc.json` + `.stc/overrides.json`）
4. VS Code 用户设置（User，仅当项目配置未显式声明该键时生效）
5. 默认值（`true`）
