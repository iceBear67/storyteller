# `stc` 与配置

`stc` 是用 Go 编写的 Storyteller 命令行工具，提供静态检查（`lint`）、构建与热监听（`build`）、脚本格式化（`fmt`）以及语言服务器（`lsp`）。

---

## 配置文件：`stc.json` 与 `.stc/overrides.json`

工作区根目录支持两份配置文件：

- **`stc.json`**：团队共享的项目配置，建议提交到版本库。
- **`.stc/overrides.json`**：开发者本机覆盖配置（例如本地测试存档路径），**不要提交到版本库**。

### 解析与合并规则

- 先读取 `stc.json`，再用 `.stc/overrides.json` 覆盖同名键。
- 顶层必须是 JSON 对象，使用**扁平点号键名**；未知键会被忽略。
- 值为 `null`、空字符串、类型错误或 JSON 损坏都会直接报错。
- 三个路径类字符串键的相对路径均相对于**工作区根目录**解析，绝对路径保持不变。

### 全部配置键

| 键名 | 类型 | 默认值 | 作用与约束 |
| --- | --- | --- | --- |
| `pack.assetsDirectory` | `string` | `"assets"` | 资源包源目录，供 `build` 与 `--watch` 使用。不能等于工作区根目录，也不能位于 `build/` 下。 |
| `pack.dataDirectory` | `string` | `"data"` | 数据包源目录，供 `lint`、`build`、`fmt` 与 `lsp` 共用。约束同上。 |
| `build.watch.outputWorldDir` | `string` | `""` | `stc build --watch` 未传 `--world` 时的默认部署目标存档目录。 |
| `editor.lintCondition` | `boolean` | `true` | VS Code 扩展是否对动作行条件表达式执行 JavaScript 诊断。 |

示例 `stc.json`：

```json
{
  "pack.assetsDirectory": "assets",
  "pack.dataDirectory": "data",
  "editor.lintCondition": true
}
```

示例 `.stc/overrides.json`：

```json
{
  "build.watch.outputWorldDir": "../../.minecraft/saves/MyTestWorld"
}
```

---

## 命令行参考

### 通用选项

可放在子命令之前或之后：

| 选项 | 可选值 | 说明 |
| --- | --- | --- |
| `--log-theme` | `auto` \| `dark` \| `light` \| `none` | 日志配色主题 |
| `--color` | `auto` \| `always` \| `never` | 终端着色控制 |
| `--verbose` / `-v` | — | 输出更详细的调试日志 |

输出约定：所有运行日志写到 `stderr`；`lint` 的诊断信息与 `fmt` 的格式化结果写到 `stdout`，便于管道重定向和脚本集成。

---

### `stc lint`

```bash
stc lint [--data <目录>] [工作区]
```

检查工作区内全部对话脚本：
- 校验工作区 `pack.mcmeta` 的必需字段；
- 检查 `<数据包目录>/<命名空间>/dialog/**/*.txt` 的语法与单文件规则；
- 检测跨命名空间的重复脚本 ID 冲突；
- 校验 `goto` 与 `expect` 的跨文件对话引用：
  - 目标属于工作区内脚本但子对话不存在 → **`error`**；
  - 目标指向工作区外未知脚本 → **`warning`**；
- 存在任意 `error` 时以非零状态码退出（不执行数据包处理管道）。

---

### `stc build`

```bash
stc build [--assets <目录>] [--data <目录>] [--world <存档目录>] [--watch] [工作区]
```

构建资源包与数据包，并按顺序执行完整数据包处理管道：

- **`--assets` / `--data`**：临时覆盖源目录（相对当前工作目录解析，优先级高于 `stc.json`；`--watch` 会监听覆盖后的目录）。两个源目录必须存在且为目录。
- **默认输出**：打包生成 `build/assets.zip` 与 `build/data.zip`（源文件保留原修改时间与权限，管线新增文件使用 `0644` 权限与构建时刻）。
- **`--world <存档目录>`**：以目录形式部署到 `<存档>/datapacks/<工作区名>/` 与 `<MC根目录>/resourcepacks/<工作区名>/`（存档父目录必须为 `saves`）。
- **`--watch`**：首次构建后持续监听 `pack.mcmeta`、`stc.json`、`.stc/overrides.json` 及源目录改动，停止变动 **200ms** 后自动重新读取配置并重建；重建失败仅打印日志，不中断监听。未传 `--world` 时自动读取 `build.watch.outputWorldDir`（仍未配置则继续输出 zip）。

#### 内置处理管线顺序

1. **`itemrewrite` Pass**：校验 `data/<ns>/item/**/*.json`，并改写 `recipe/` 与 `loot_table/` 中的 `#<定义ID>` 引用（改写后的 JSON 使用 2 空格缩进、按键字母序输出、保留末尾换行；未改写文件按原字节拷贝）。详见[自定义物品参考](/reference/items#配方与战利品表改写-stc-build-itemrewrite-pass)。
2. **动画导出**：将 `data/<ns>/animation/**/*.json` 规范化后复制到资源包 `assets/<ns>/geckolib/animations/`（`timeline` 数组事件用换行拼接；冲突或格式非法时构建失败）。

---

### `stc fmt`

```bash
stc fmt [路径|-]
```

格式化对话脚本（仅调整空白与换行，不改动语义，容忍存在语法错误的文件）：

- 传入**文件或目录**：若目标目录含 `pack.mcmeta` 则按工作区读取 `pack.dataDirectory`（`pack.mcmeta` 无效时失败）；不含 `pack.mcmeta` 时直接格式化该目录下的 `.txt` 文件。
- 传入 **`-`**：从 `stdin` 读取并向 `stdout` 输出格式化结果（VS Code 扩展使用此模式）。
- **格式化规则**：说话人冒号前无空格后保留 1 个空格、条件 `)` 后保留 1 个空格、分界线前保留空行、对白与命令动作之间保留空行、`#` 注释符后保留空格、去除行首尾多余空白、统一 LF 换行并确保文件末尾换行。

---

### `stc lsp`

```bash
stc lsp
```

通过 `stdin`/`stdout` 运行语言服务器（通常由 VS Code 扩展自动启动）：

- **工作区发现**：从打开的文档向上查找 `stc.json`；找不到时按 `data/<命名空间>/dialog/` 推断数据包目录。
- **能力清单**：语义高亮、全量诊断（包含状态键字符集 `[A-Za-z0-9_.-+]` 校验；选择器仅校验类型与方括号配对）、转到定义、子对话重命名（默认对话需通过重命名文件完成；跨文件重命名目标存在多命名空间冲突时拒绝），以及供扩展查询状态键的自定义命令 `storyteller.stateSymbols`。
