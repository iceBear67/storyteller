# 工程最佳实践

结合 `stc` 与 VS Code 扩展的设计特性，这一页整理了一套适合单人长篇地图与多人协作团队的工程规范。

## 版本控制（Git）与团队协作

### 推荐 `.gitignore`

把本机路径覆盖文件与构建输出排除在版本库之外，只提交源码和共享配置：

```text
# 本地测试存档覆盖配置（每人路径不同）
.stc/

# stc build 输出的压缩包
build/
```

### `stc.json` 与 `.stc/overrides.json` 分工

- **`stc.json` 提交入库**：统一团队的 `pack.assetsDirectory`、`pack.dataDirectory` 和 `editor.lintCondition`，保证所有人拉取仓库后行为一致；
- **`.stc/overrides.json` 各自维护**：每位成员用 `Storyteller: Select Minecraft World` 绑定自己电脑上的测试存档，互不干扰。

## 目录与命名空间规划

### 按模块拆分子目录，防止脚本 ID 冲突

对话脚本 ID 由 `dialog/` 下的相对路径决定，**不含命名空间**。中大型 RPG 地图建议从一开始就按章节或地点分层，而不是全堆在 `dialog/` 根目录：

```text
data/myrpg/
├── dialog/
│   ├── common/          # 公共提示、通用商店/旅馆模板
│   ├── chapter1/        # 第一章主线
│   └── town_harbor/     # 港口区域支线与居民对话
├── npc/
│   ├── templates/       # 供 extends 复用的基础模板（如 base_guard.json）
│   └── town_harbor/     # 具体角色定义
├── item/
├── animation/
├── skill/
└── scripts/
```

### 脚本函数导出命名防冲突

与对话脚本不同，`.mjs` 脚本函数的 ID 为 `<命名空间>:<导出名>`（子目录不参与 ID）。如果按功能拆了多个 `.mjs` 文件，建议给导出函数加上模块前缀（如 `questLighthouseSettle`、`combatRegisterWarden`），避免同一命名空间内导出重名导致重载失败。

## 单一事实来源原则

充分利用 `stc build` 的构建管线，避免手动维护重复文件：

1. **GeckoLib 动画只维护一份**：始终放在 `data/<命名空间>/animation/` 下，由 `stc build` 自动同步到资源包 `assets/<命名空间>/geckolib/animations/`；不要再手动往 `assets/` 里复制动画文件（否则会触发冲突报错）。
2. **自定义物品统一走 `#<定义ID>`**：配方与战利品表一律使用 `#<定义ID>` 引用自定义物品，不要手写冗长的 `fabric:custom_data` 或复制整段 `components`，既减少漂移又能享受构建期严格校验。
3. **始终用 `stc build` 产出发布包**：开发阶段用 `storyteller.watch`（`stc build --watch`）实时同步，对外发布时直接运行 `stc build` 生成干净的 `build/assets.zip` 与 `build/data.zip`。

## 配合编辑器获得最佳类型提示

VS Code 扩展的条件表达式补全与诊断依赖静态扫描对话脚本中的 `set`/`add`/`sub`/`del` 命令：

- 状态键尽量使用**合法 JS 标识符**（字母/下划线开头，仅含字母、数字、下划线），既方便在 `(expr)` 中直接引用，也能获得完整自动补全；
- 对同一个状态键保持类型一致（不要一会儿 `set stage 1`，一会儿 `set stage "done"`），否则推断类型会退化为 `any`；
- 如果某个状态键只在 `.mjs` 脚本里写入、从未在对话脚本里 `set` 过，可以在初始化段落或文档约定中显式初始化，或在项目 `stc.json` 中按需调整 `editor.lintCondition`。

## 发布前检查与 CI 集成

在发布地图版本或配置 GitHub Actions 等持续集成流程时，推荐按顺序执行三条命令做自动质检与打包：

```bash
# 1. 静态检查所有对话语法、重名 ID 与跨文件引用（有 error 返回非零退出码）
stc lint

# 2. 构建数据包与资源包（同步触发物品定义校验、配方/战利品改写与动画校验）
stc build
```

配合在 VS Code 中开启保存时自动格式化（底层调用 `stc fmt -`），可以确保多人协作提交的对话脚本始终保持统一的空行与缩进风格，大幅减少 Git 合并冲突。
