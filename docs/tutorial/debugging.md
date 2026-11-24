# 调试与排错

在实际搭图测试过程中，遇到重载失败、对话停住、选项点不动或状态不符合预期时，可以用这一章提供的调试命令和 FAQ 快速定位问题。

## 全局调试模式：`/st debug`

执行 `/st debug` 可随时开关全局调试模式（不写入存档，重启自动关闭）。开启后提供四项辅助能力：

1. **实体线框可视化**：
   - `collision_trigger`：**红色**区域线框
   - `interact_trigger`：**绿色** 1×1 线框
   - `block_trigger`：**蓝色**方块线框
   - `storyteller:character`：**黄色**包围盒 + 轮廓高亮
2. **聊天栏脚本回显**：对白含条件、点击命令、颜色或内联命令时，以及命令/等待动作执行时，聊天栏会附带灰色原始脚本行。
3. **异常广播**：条件表达式、`check` 或 `st_predicate` 求值报错时，将错误原因直接广播到聊天栏。
4. **测试存档广播**：配合 `announceWorld: true` 向 VS Code 广播当前测试存档路径。

> **[截图占位]**：开启 `/st debug` 后，场景中显示的触发实体彩色线框与聊天栏脚本回显。

::: tip 用原版调试棒查看触发器配置
手持 `minecraft:debug_stick` 右键或左键触发实体，会在聊天栏直接打印其全部 NBT 属性且不触发绑定的命令。
:::

## 四个常用诊断命令

以下命令**无需先开启 `/st debug`**，随时可用：

| 命令 | 作用 | 适用场景 |
| --- | --- | --- |
| `/st debug trace` | 打印当前玩家的对话层级、脚本与动作下标 | 怀疑对话停在 `[wait]`、或 `return` 未按预期退出 |
| `/st debug dump` | 打印当前玩家的全部状态键与值 | 核对状态是否写入、数值/文本类型是否符合预期 |
| `/st debug dump global` | 打印全部全局状态 | 排查全服共享状态 |
| `/st debug dump frame` | 打印挂起状态、`expect` 白名单与可点击命令 | 排查对话挂起或点击报不允许跳转 |

## 常见问题（FAQ）

### `/reload` 提示 `Reload failed; keeping old data`
1. 先看 VS Code 的「问题（Problems）」面板有没有标红语法错误；
2. 若对话脚本无报错，打开游戏目录 `logs/latest.log` 从末尾搜索 `storyteller`，日志会给出具体出错文件与行号（常见原因：JSON 语法错误或未知字段、NPC `extends` 指向不存在的父定义、不同命名空间下出现同名对话脚本 ID）。

### 对话突然停住不动了
1. 执行 `/st debug dump frame`：
   - 若 `suspended` 为 `true`，说明某行 `(条件)` 求值抛出了异常（常见原因：对未创建的列表直接调用 `.includes()`，或表达式没有返回布尔值）。修复脚本并 `/reload` 会自动解除挂起，也可用 `/st debug suspend` 手动恢复。
2. 若未挂起，执行 `/st debug trace`，确认是否停在 `[wait]` 上，或某个选项分支结尾漏写了 `[return all]` 导致退回外层继续等待。

### 点击聊天栏里的选项没反应或报错
- **`Unknown action token`**：脚本刚重载过，或服务器重启过（点击允许集合仅存内存，重启后旧聊天记录中的按钮会失效）。重新触发对话即可。
- **`Action token was already used`**：该选项未加 `repeatable;`，已被点过一次。
- **`Dialog is not allowed by the current frame`**：当前对话执行过 `expect`，而点击的 `goto` 目标不在允许列表内。

### `/st reset` 之后任务进度还在
无参数的 `/st reset` 只清空**正在进行的对话、挂起标记和点击权限**，不会删除 `set`/`add` 写入的普通状态键。测试时想直接重跑任务或清空存档状态，可使用 `/st reset player`（清空当前或指定玩家的全部状态）、`/st reset global`（清空全局状态）或 `/st reset all`（清空全局及所有玩家状态），也可手动 `/state del <键名>`。

### `collision_trigger` 重进存档后重复触发
区域内玩家名单仅存内存，重连或重载区块时会再次触发 `enter`。只触发一次的入口请在 `enter` 开头加上 `check !visited_xxx; set visited_xxx true; ...`。

### 配方或战利品表里的 `#myrpg:item` 没生效
确认你是通过 VS Code 的 `storyteller.watch`（或 `stc build`）构建同步到存档的，而不是直接拷贝了源文件。

::: details 英文解析报错速查
如果在 `logs/latest.log` 中看到具体的英文报错（如 `Speaker is empty`、`Invalid selector`、`Flow command cannot be used in an inline command` 等），可在[脚本文法参考：常见解析与加载错误表](/reference/syntax#常见解析与加载错误表)中按原句对照排查。
:::
