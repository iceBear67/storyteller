# DOCS_INDEX

代码与文档章节映射索引。完成代码、配置或工具链改动后，对照本表同步更新受影响的文档条目；增删文档或章节时同步更新本文件。

路径缩写：
- `K/` = `src/main/kotlin/io/ib67/mods/storyteller/`
- `C/` = `src/client/kotlin/io/ib67/mods/storyteller/client/`
- `T/` = `toolchain/`

---

## 参考（`docs/reference/`）

| 文档 | 章节 | 关联代码 |
| --- | --- | --- |
| `docs/reference/syntax.md` | 文件/行类型/分界线/条件/命令/对白/报错表 | `K/dialog/DialogParser.kt`, `K/dialog/DialogRef.kt`, `K/dialog/Actions.kt`, `K/dialog/ParsedSelector.kt`, `K/dialog/DialogScriptRegistry.kt` |
| `docs/reference/syntax.md` | 说话人渲染与配色 | `K/dialog/runner/SimpleDialogueTextRenderer.kt`, `K/dialog/runner/NpcDialogueTextRenderer.kt` |
| `docs/reference/syntax.md` | 裸名补前缀、`repeatable`、`wait`、后处理 Passes | `K/dialog/runner/CommandExecutor.kt`, `K/dialog/pass/WaitActionPass.kt`, `K/dialog/pass/CommandTokenPass.kt`, `K/dialog/CommandTokenRegistry.kt` |
| `docs/reference/runtime.md` | Frame 栈、动作推进与时长、NPC 演出 | `K/dialog/session/DialogFrame.kt`, `K/dialog/session/DialogDirector.kt`, `K/dialog/session/DialogSessionRunner.kt`, `K/dialog/session/ActionTickContext.kt`, `K/ActionEvents.kt` |
| `docs/reference/runtime.md` | 点击 Token 生命周期、条件异常与挂起 | `K/dialog/CommandTokenRegistry.kt`, `K/commands/ActionCommands.kt`, `K/dialog/runner/ScriptConditionEvaluator.kt`, `K/state/PlayerState.kt` |
| `docs/reference/commands.md` | 权限矩阵、`/st`、`/state`、`/st debug` | `K/commands/StorytellerCommands.kt`, `K/commands/ActionCommands.kt`, `K/commands/ScriptCommands.kt`, `K/commands/ScriptRunCommand.kt`, `K/commands/GiveItemCommand.kt`, `K/commands/CommandArguments.kt`, `K/commands/DialogRefArgument.kt` |
| `docs/reference/commands.md` | 调试回显、线框同步 | `K/DebugToggleEvent.kt`, `K/dialog/runner/DebugActionRenderer.kt`, `K/net/DebugStateBroadcaster.kt`, `K/net/DebugStatePayload.kt`, `C/DebugState.kt`, `C/TriggerDebugRenderer.kt` |
| `docs/reference/conditions.md` | GraalJS 条件表达式与沙箱、Frame 变量 | `K/dialog/runner/ScriptConditionEvaluator.kt`, `K/dialog/runner/ConditionEvaluator.kt`, `K/state/StateView.kt` |
| `docs/reference/conditions.md` | 原版选择器 `st_key`/`st_value`/`st_predicate` | `K/commands/StateSelectorOptions.kt` |
| `docs/reference/state.md` | 存档路径与读写、`dialogIntervalTicks`、校验和、迁移矩阵 | `K/state/StateManager.kt`, `K/state/PlayerState.kt`, `K/state/DialogFrameCodec.kt`, `K/state/TypedKeyMapCodec.kt`, `K/state/InternalStateListeners.kt`, `K/KnownKeys.kt`, `K/dialog/DialogScriptChecksum.kt`, `K/dialog/DialogScriptReloadEvent.kt` |
| `docs/reference/configuration.md` | `config/storyteller.json`、世界发现广播 | `K/settings/StorytellerGlobalConfig.kt`, `K/WorldAnnouncementBroadcaster.kt` |
| `docs/reference/configuration.md` | `data/storyteller/settings.json`、`load` 钩子 | `K/settings/StorytellerSettings.kt`, `K/settings/StorytellerConfig.kt`, `K/settings/StorytellerConfigLoader.kt`, `K/Storyteller.kt` |
| `docs/reference/script-functions.md` | 模块规范、`/st run`、`{player,global,view,param,ctx}`、类型限制 | `K/script/ScriptFunctionRegistry.kt`, `K/script/ScriptFunctionRunner.kt`, `K/script/ScriptStateView.kt`, `K/script/ScriptParamView.kt`, `K/script/ScriptCommandContext.kt`, `K/commands/ScriptRunCommand.kt`, `K/commands/ScriptFunctionArgument.kt` |
| `docs/reference/entities.md` | 三种触发实体、调试棒交互 | `K/entity/CollisionTrigger.kt`, `K/entity/InteractTrigger.kt`, `K/entity/BlockTrigger.kt`, `K/entity/BlockCancelStrategy.kt`, `K/entity/BlockPlaceEvents.kt`, `K/entity/TriggerEvents.kt`, `K/mixin/BlockItemPlaceMixin.kt`, `C/TriggerDebugRenderer.kt` |
| `docs/reference/npc.md` | NPC 定义与继承、角色实体渲染/物理 | `K/npc/NpcRegistry.kt`, `K/npc/NpcSpec.kt`, `K/npc/NpcSpecParser.kt`, `K/npc/NpcParser.kt`, `K/npc/NpcTemplate.kt`, `K/npc/NpcName.kt`, `K/entity/Character.kt`, `K/entity/CharacterEvents.kt`, `C/CharacterRenderer.kt`, `C/CharacterGeoRenderer.kt`, `C/CharacterRenderState.kt` |
| `docs/reference/npc.md` | 内置 Goal、`use_skill`、动画与技能、脚本 Goal | `K/npc/goal/NpcGoalParser.kt`, `K/npc/goal/UseSkillGoal.kt`, `K/npc/goal/GoalCondition.kt`, `K/npc/goal/GoalQueries.kt`, `K/npc/goal/ScriptGoalFactory.kt`, `K/npc/goal/ParameterizedGoal.kt`, `K/npc/skill/SkillController.kt`, `K/npc/skill/SkillControllerParser.kt`, `K/npc/skill/SkillResources.kt` |
| `docs/reference/items.md` | 自定义物品定义、`/st give`、6 交互组件 | `K/item/CustomItemRegistry.kt`, `K/item/CustomItemSpec.kt`, `K/item/ItemAction.kt`, `K/item/ItemInteractionComponents.kt`, `K/item/ItemInteractionEvents.kt`, `K/item/ItemConsumeEvent.kt`, `K/mixin/LivingEntityCompleteUsingItemMixin.kt`, `K/commands/GiveItemCommand.kt`, `K/commands/CustomItemArgument.kt` |
| `docs/reference/items.md` | 配方与战利品表 `#<ID>` 改写 | `T/stc/internal/itemrewrite/itemrewrite.go`, `T/stc/internal/itemrewrite/rewrite.go` |

---

## 工具链（`docs/toolchain/`）

| 文档 | 章节 | 关联代码 |
| --- | --- | --- |
| `docs/toolchain/workspace.md` | 目录布局、`pack.mcmeta`、产物映射、部署规则 | `T/stc/internal/workspace/workspace.go`, `T/stc/internal/datapack/pack.go`, `T/stc/internal/datapack/animations.go`, `T/stc/internal/command/build.go` |
| `docs/toolchain/stc.md` | `stc.json`/`.stc/overrides.json`、`lint`/`build`/`fmt`/`lsp`、管线 | `T/stc/main.go`, `T/stc/internal/workspace/config.go`, `T/stc/internal/command/*`, `T/stc/internal/datapack/pipeline.go`, `T/stc/internal/dialog/*`, `T/stc/internal/server/*`, `T/stc/internal/logging/logging.go` |
| `docs/toolchain/vscode.md` | 扩展配置、自动下载管理、`storyteller.watch`、世界发现、条件类型推断 | `T/vscode-ext/package.json`, `T/vscode-ext/extension.js`, `T/vscode-ext/stcPath.js`, `T/vscode-ext/toolchain.js`, `T/vscode-ext/config.js`, `T/vscode-ext/watch.js`, `T/vscode-ext/broadcast.js`, `T/vscode-ext/conditions.js`, `T/vscode-ext/syntaxes/storyteller-dialog.tmLanguage.json`, `.github/workflows/publish-toolchain.yml` |
| `docs/toolchain/best-practices.md` | Git、目录拆分、单源维护、CI | `T/stc/internal/workspace/*`, `T/stc/internal/command/*`, `T/vscode-ext/conditions.js` |

---

## 进阶教程（`docs/advanced/`）

| 文档 | 章节 | 关联代码 |
| --- | --- | --- |
| `docs/advanced/custom-goals.md` | MC Goal 调度、脚本 Goal 工厂、巡逻实战 | `K/entity/Character.kt`, `K/npc/goal/NpcGoalParser.kt`, `K/npc/goal/ScriptGoalFactory.kt`, `K/npc/goal/ParameterizedGoal.kt`, `K/npc/goal/GoalQueries.kt`, `K/settings/StorytellerConfig.kt` |
| `docs/advanced/skill-controller-goal.md` | `SkillController`/`SkillPlayback`、Boss 多阶段实战 | `K/npc/skill/SkillController.kt`, `K/npc/skill/SkillControllerParser.kt`, `K/npc/skill/SkillResources.kt`, `K/npc/goal/ScriptGoalFactory.kt`, `K/npc/goal/ParameterizedGoal.kt` |

---

## 教程（`docs/tutorial/`）与站点配置

| 文档 | 覆盖主题 | 关联代码 |
| --- | --- | --- |
| `docs/tutorial/setup.md` | 依赖版本、`pack.mcmeta`、VS Code 自动管理与世界发现 | `gradle.properties`, `src/main/resources/fabric.mod.json`, `K/settings/StorytellerGlobalConfig.kt`, `K/WorldAnnouncementBroadcaster.kt`, `T/vscode-ext/broadcast.js`, `T/vscode-ext/watch.js`, `T/stc/internal/workspace/*` |
| `docs/tutorial/dialogue-basics.md` | 对白/旁白/颜色、观众与 `settings.json`、命令、`---`/`goto`/`expect`/`wait`/`return all`/`repeatable`、状态与 `$...$`、节奏 | `K/dialog/DialogParser.kt`, `K/dialog/pass/*`, `K/dialog/session/*`, `K/commands/ScriptCommands.kt`, `K/settings/StorytellerSettings.kt` |
| `docs/tutorial/state-and-quests.md` | 玩家/全局状态、`set`/`add`/`sub`/`del`/`get`/`size`、条件与 `??`、`check`、保留键 | `K/commands/ScriptCommands.kt`, `K/state/StateManager.kt`, `K/state/StateView.kt`, `K/dialog/runner/ScriptConditionEvaluator.kt`, `K/KnownKeys.kt` |
| `docs/tutorial/world-integration.md` | 三种触发实体、`st_key`/`st_value`/`st_predicate`、`.mjs` 脚本函数 | `K/entity/*Trigger.kt`, `K/commands/StateSelectorOptions.kt`, `K/script/*`, `K/commands/ScriptRunCommand.kt` |
| `docs/tutorial/npc.md` | NPC 字段、`extends`、物品栏、内置 Goal | `K/npc/NpcSpecParser.kt`, `K/npc/NpcParser.kt`, `K/npc/goal/NpcGoalParser.kt`, `K/entity/Character.kt` |
| `docs/tutorial/items.md` | 自定义物品概念与 3 字段、6 交互组件、`/st give`、NPC `customItem`、`#<ID>` 配方/战利品 | `K/item/*`, `K/commands/GiveItemCommand.kt`, `T/stc/internal/itemrewrite/*` |
| `docs/tutorial/npc-skills.md` | GeckoLib 路径、JSON/JS 技能、`storyteller:emit`、`storyteller:use_skill` | `K/npc/skill/*`, `K/npc/goal/UseSkillGoal.kt`, `T/stc/internal/datapack/animations.go` |
| `docs/tutorial/example-quest.md` | 端到端案例（触发器 + 对话 + 物品 + GeckoLib 技能 + `.mjs`） | 上述全部子系统（核心语法/命令/NPC/物品/技能签名变更时核对示例可运行性） |
| `docs/tutorial/debugging.md` | `/st debug`、线框、调试棒、`trace`/`dump`/`suspend`、FAQ | `K/commands/StorytellerCommands.kt`, `K/dialog/runner/DebugActionRenderer.kt`, `K/entity/TriggerEvents.kt`, `C/TriggerDebugRenderer.kt` |
| `docs/.vitepress/syntaxes/*.tmLanguage.json` | 文档 `dialog` 与 `mcfunction` 代码高亮 | `K/dialog/DialogParser.kt`, `K/commands/*`, `T/stc/internal/dialog/highlight.go` |
| `docs/index.md`、`docs/.vitepress/config.mts` | 首页与侧边栏导航 | 增删文档页面时同步 |
| `docs/llms.txt` | 全量知识库摘要 | 任一子系统语法、字段、默认值或边界行为变更时同步 |
| `agent-docs/data-pack-reload.md` | 重载、加入、重启与 `/st reset` 行为 | `K/Storyteller.kt`, `K/dialog/DialogScriptRegistry.kt`, `K/npc/NpcRegistry.kt`, `K/state/StateManager.kt` |
