# AGENTS.md

## 项目概况

Fabric 模组，使用 Kotlin 编写，目标 Minecraft 26.3。数据包脚本驱动对话系统：按游戏刻显示对白、执行命令，把玩家对话进度写入世界存档。模组还提供 JavaScript 脚本函数、NPC 行为与技能、自定义物品和三种触发实体。构建使用 Gradle Kotlin DSL 与 Fabric Loom。

## 构建与运行

仓库只有 `gradle/wrapper/gradle-wrapper.properties`，没有 wrapper jar，使用 sdkman 提供的 Gradle：

```bash
export JAVA_HOME=~/.sdkman/candidates/java/25.0.1-amzn
export PATH=$JAVA_HOME/bin:~/.sdkman/candidates/gradle/current/bin:$PATH

gradle build
gradle runClient
gradle runServer
gradle compileKotlin
gradle remapJar
gradle test
```

`build.gradle.kts` 指定 Java 25 工具链，`JAVA_HOME` 必须指向 Java 25。测试使用 JUnit 6。

条件表达式、脚本函数与 NPC 行为条件由 GraalJS 求值。`graalJsModules` 列出的模块通过 `include` 打进模组 jar，版本由 `graalJsVersion` 统一指定。打包前，`shrinkGraalIcu` 按 `gradle/graaljs-icu.pro` 裁剪 ICU4J 的字符集转换器、转换表和 Native Image 配置。升级 GraalJS 时，检查新版本是否使用这些功能。`gradle test` 从构建产物读取 GraalJS 依赖。事件使用 `io.ib67.kiwi:event`，同样通过 `include` 打包。

## 版本配置

Minecraft、Fabric 与 GeckoLib 版本集中在 `gradle.properties`：`minecraft_version`、`loader_version`、`kotlin_loader_version`、`fabric_version`、`geckolib_version`。

- `build.gradle.kts` 的 Kotlin 插件版本为 2.4.21，`kotlin_loader_version` 必须以 `+kotlin.2.4.21` 结尾，否则语言层拒绝加载。
- GeckoLib 依赖名为 `geckolib-fabric-<minecraft_version>`，`fabric.mod.json` 的 `depends.geckolib` 使用 `geckolib_version` 展开。
- 升级 Fabric 时按 https://modmuss50.me/fabric.html 同时更新四个 Fabric 相关属性，并同步 Kotlin 插件版本。

## 源集与包结构

`loom { splitEnvironmentSourceSets() }` 把代码分成两个源集，`loom.mods` 把两者注册为模组 `storyteller`：

- `src/main`：通用代码，服务端与客户端都会加载，入口为 `io.ib67.mods.storyteller.Storyteller`。
- `src/client`：客户端代码，入口为 `io.ib67.mods.storyteller.client.StorytellerClient`。

入口点在 `src/main/resources/fabric.mod.json` 的 `entrypoints` 中声明。通用代码不能引用客户端源集，客户端源集可以引用通用源集。

跨组件事件通过 `Storyteller.events` 传递；`FabricEvents` 把 Fabric 回调转发到同一个 `EventBus`，组件用 `listen` 与 `listenFabric` 注册。

`src/main/kotlin/io/ib67/mods/storyteller` 下的包：

- `dialog`：对话模型、`DialogParser`、`DialogScriptRegistry`、`CommandTokenRegistry` 与校验和。
- `dialog/pass`：`DialogScriptPass`、`WaitActionPass`、`CommandTokenPass`。
- `dialog/runner`：条件求值、动作渲染与命令执行。
- `dialog/session`：`DialogFrame`、`DialogDirector`、`DialogSessionRunner` 与 `ActionTickContext`。
- `commands`：`/st`、`/state`、点击命令入口、脚本函数运行、物品发放与选择器字段。
- `entity`：三种触发实体、`Character` 与事件处理。
- `event`：kiwi `EventBus` 的发布扩展与 Fabric 回调桥接。
- `item`：自定义物品定义、注册表、交互组件与事件。
- `npc`：NPC 定义解析、`NpcRegistry` 与模板；`npc/goal` 行为；`npc/skill` 技能与动画时间轴。
- `script`：数据包 JavaScript 脚本函数的注册、执行与状态视图。
- `settings`：`settings.json`、配置脚本加载、`StorytellerConfig` 与 `StorytellerGlobalConfig`。
- `state`：玩家状态、全局状态、视图与 NBT 编解码。
- `net`：调试状态数据包与广播。
- `util`：`TypedKey`、`TypedKeyMap`、`EventPublishingMap` 与 JSON 辅助函数。
- 根包：`Storyteller`、`ActionEvents.kt` 中的 `renderDialogue` 与 `playCharacterSpeech`、`KnownKeys`、`DebugToggleEvent`、`WorldAnnouncementBroadcaster`。

## 文档

- `DOCS_INDEX.md`：文档章节与源码文件的精简映射索引。
- `docs/tutorial/`：入门教程（Getting Started）；`docs/advanced/`：进阶专题教程（Advanced）；`docs/toolchain/`：工具链文档（工作区结构、`stc` 与配置、VS Code 扩展、工程最佳实践）；`docs/reference/`：完整技术参考（Reference）；`docs/llms.txt`：面向 LLM 的浓缩知识库。
- `docs/.vitepress/syntaxes/`：VitePress（Shiki）自定义语法高亮定义（`mcfunction` 与 `storyteller-dialog`）。
- `agent-docs/data-pack-reload.md`：数据包重载、玩家加入、跨服务器重启与 `/st reset` 的行为说明。
- `toolchain/AGENTS.md`：`stc` 与 VS Code 扩展的工作区配置、命令、数据包处理管道与测试工作区。

### 人类文档的读者背景假设与编写约定

编写或修改 `docs/` 下的文档时，按三个层级区分读者假设：

- **共同前提**：读者非常熟悉 Minecraft 本体，理解数据包与资源包的概念，并对原版命令（目标选择器、NBT、`/execute` 等）有一定了解，无需科普 Minecraft 基础知识。
- **教程（`docs/tutorial/`）**：假设读者**不具备计算机专业或编程背景**。正文避免生硬的计算机术语，从具体场景切入自然引出功能，强调创作流程与实用习惯；必要的底层机制与技术细节使用 VitePress 可折叠块（`::: details`）收纳。章节标题不加数字编号；`stc` 由 VS Code 扩展在缺失时自动管理，不要求用户手动安装或配置 `PATH`；调试与 FAQ 置于实战案例之后。
- **进阶教程（`docs/advanced/`）**：针对单个复杂主题（如 MC Goal 调度系统与自定义 JS Goal）的深度教学。**允许使用计算机专业术语**，可以假设读者具备基本编程与软件工程常识。
- **参考（`docs/reference/`）**：事无巨细，精确记录全部语法、字段、默认值、权限与边界行为；可在正文具体机制处附带指向仓库 `master` 分支源码文件（不精确到行号）的 GitHub 链接，文档开头不要带「相关源码」引用块。

### 修改后同步文档

**每次完成代码、配置或工具链修改后，必须对照 `DOCS_INDEX.md` 检查所有关联的文档条目**，按对应层级的编写约定同步调整受影响的文档（包括 `docs/llms.txt` 与语法高亮定义），若增删了文档章节或源码文件则一并更新 `DOCS_INDEX.md`，并在修改 `docs/` 后运行 `npm run docs:build` 验证。对话脚本的完整文法写在 `DialogParser` 的 KDoc 中，修改解析行为时同步更新该说明与 `DialogParserTest`。

## 全局配置

`config/storyteller.json` 保存与具体世界无关的客户端或服务器配置，由 `StorytellerGlobalConfig.load()` 在启动时读取；文件不存在时写入默认内容。配置对象统一使用 Gson 反序列化，不手写逐字段读取 JSON 的代码。反序列化失败直接抛出异常，让启动失败。

`announceWorld` 默认为 `false`。只有它为 `true` 时才创建 `WorldAnnouncementBroadcaster`；广播仍然需要 `/st debug` 开启，每 20 游戏刻组播一次世界名称与路径。修改配置后需要重启客户端或服务器。

## 数据包重载

`Storyteller.onInitialize` 注册的服务端数据包监听器：

| 注册 ID | 类 | 读取内容 |
| --- | --- | --- |
| `storyteller:settings` | `StorytellerSettingsRegistry` | `data/storyteller/settings.json` |
| `storyteller:script_functions` | `ScriptFunctionRegistry` | `data/<命名空间>/scripts/*.mjs` |
| `storyteller:settings_load` | `StorytellerConfigLoader` | 执行 `settings.json` 的 `load` 函数 |
| `storyteller:dialog_scripts` | `DialogScriptRegistry` | `data/<命名空间>/dialog/*.txt` |
| `storyteller:item_specs` | `CustomItemRegistry` | `data/<命名空间>/item/*.json` |
| `storyteller:npc_specs` | `NpcRegistry` | `data/<命名空间>/npc/*.json` |

`settings.json` 文件存在时，`defaultAudienceSelector` 为必需字段，可选数组 `load` 列出配置脚本函数。`StorytellerConfigLoader` 按顺序调用这些函数，传入本次加载的 `StorytellerConfig`；函数通过 `registerGoal` 与 `registerSkill` 注册脚本行为与技能。重复的标识符、未知函数与脚本异常都会让加载失败。

监听器安装顺序为：settings 先于 config 与 dialog，script_functions 先于 config，config 与 item_specs 先于 npc_specs。`SimplePreparableReloadListener` 的 prepare 阶段并发执行，顺序只约束 apply；`DialogScriptRegistry.load` 直接从当前 `ResourceManager` 读取设置，保证脚本解析使用本轮的 `defaultAudienceSelector`。

`NpcRegistry` 通过 `DataResourceLoader` 取得注册表。服务器运行后，它把 apply 结果暂存，等 `EndDataPackReload` 报告成功后再替换快照；服务器启动前直接安装。重载失败时旧快照继续使用。

## 对话与执行

`DialogParser` 返回原始脚本：命令动作与点击命令带 `CommandInvocation.Raw`。`DialogScriptRegistry` 安装脚本表时按优先级执行 `WaitActionPass`（拆分 `wait`、截断 `return` 之后的内容）与 `CommandTokenPass`（注册 token），用 `DialogScriptChecksum` 计算内容校验和，构建包含原始脚本、处理后脚本与校验和的快照。

每个玩家在 `PlayerState` 中保存 `DialogFrame` 列表。`DialogDirector` 负责压入、弹出与替换 frame；`DialogSessionRunner` 每个服务器游戏刻只推进顶层 frame。动作开始时求值一次条件，通过后发布 `ActionTickContext`（字段为 `player`、`frame`、`action`、`ticksSinceAction`），监听器用 `ticksSinceAction == 0` 识别动作开始。对白等待 `20 + 人物名称与字面文本长度` 个游戏刻，上限 200；命令动作每个游戏刻执行一条；`wait` 等待指定游戏刻或永久等待。frame 的 `intervalTicks` 在压入时取自全局状态 `dialogIntervalTicks`，默认 1。

`renderDialogue` 监听 `ActionTickContext`，把渲染结果发送给动作的观众选择器匹配到的玩家；动作没有写观众选择器时使用 `defaultAudienceSelector`。渲染器链为 `NpcDialogueTextRenderer` 包裹 `SimpleDialogueTextRenderer`，调试模式使用 `DebugActionRenderer`。`playCharacterSpeech` 在同一事件上查找附近同名角色并播放声音。

点击命令与独立命令动作都由 `CommandTokenPass` 注册 token。点击文本发送时把 token 加入接收者的允许集合；`/st run_action <token>` 校验允许集合与已用记录后执行，`repeatable` token 可以重复使用。`DialogDirector` 在压入与弹出对话时替换允许集合。脚本重载清空 token 表与已用记录，校验和变化时同时清空允许集合。

条件求值异常包装为 `ConditionEvaluationException`。`DialogSessionRunner` 捕获后设置 `PlayerState.dialogSuspended`，记录日志；调试模式开启时广播给全部玩家。挂起状态由 `/st debug suspend`、`/st reset` 或脚本校验和变化解除。

## 状态与存档

`TypedKeyMap` 委托底层 `MutableMap` 实现 `Map<String, Any>` 的读取接口，并提供按名称读写类型化值的方法。`EventPublishingMap` 包装底层 Map，在写入、删除、清空后发布 `MapChangeEvent`。`TypedKey` 的类型转换由构造参数传入的闭包完成。

`PlayerState` 使用 `KnownKeys` 中的键保存 frame 列表、脚本校验和与挂起标记，`currentFrame` 返回顶层 frame。`StateManager` 持有在线玩家的 `PlayerState` 与 `globalState`，在玩家首次访问与加入时加载状态：

- 玩家状态：`<世界存档>/data/storyteller/players/<uuid>.nbt`
- 全局状态：`<世界存档>/data/storyteller/global.nbt`

服务器保存、服务器停止与玩家断开时写入；写入先写临时文件再原子替换，只有 dirty 的状态写盘。玩家离线后的进度只能来自 `PlayerState` 字段。

玩家加入时比较 `PlayerState.dialogScriptChecksum` 与当前脚本表校验和；不一致时清空 frame 与挂起标记并写入新校验和。`/st reset` 清空执行玩家的 frame、挂起标记与允许集合，并写入当前校验和。

`StateView` 合并玩家状态与全局状态，玩家同名键优先，并处理 frame 派生变量、内部键过滤与 `global` 映射。`dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 不进入视图，也不能通过状态命令访问。`StateSelectorOptions` 向原版实体选择器注册 `st_key`、`st_value`、`st_predicate`，只匹配玩家。

## 触发实体与调试

三个无外观实体由 `/summon` 与 NBT 生成。命令通过 `CommandExecutor.run(player, "@s", command)` 以触发玩家为执行者运行，权限为管理员级别；裸写的 `goto`、`expect`、`check`、`return`、`try` 自动补 `st` 前缀，裸写的状态命令自动补 `state` 前缀。

- `collision_trigger`：`x1`、`y1`、`z1`、`x2`、`y2`、`z2` 是相对实体位置的两个角点偏移，`enter` 与 `leave` 在进入、离开区域时运行。区域内的玩家集合只保存在内存。
- `interact_trigger`：`runAttack` 与 `runInteract` 在攻击、交互时运行，并阻止原版处理。
- `block_trigger`：`runPlace` 与 `runBreak` 在实体所在方块的放置、破坏时运行，`cancel`（默认 `never`，支持 `always`、`onFailure`、`onSuccess`）控制是否取消放置与破坏；放置事件由 `BlockItemPlaceMixin` 发布。

`TriggerEvents` 与 `CharacterEvents` 在构造函数中注册回调。`/st debug` 切换全局调试状态，需要游戏管理员权限；`DebugToggled` 通知 `TriggerEvents` 与 `DebugStateBroadcaster`。`DebugStatePayload` 把状态同步到客户端 `DebugState`，`TriggerDebugRenderer` 绘制线框。调试模式下，尚未加载的触发实体在构造时读取当前状态，已加载的实体由 `TriggerEvents` 更新；调试棒可以查看触发实体属性。`WorldAnnouncementBroadcaster` 仅在 `announceWorld` 开启时创建，调试模式下每 20 游戏刻组播一次世界名称与路径。

## NPC 与角色

`NpcRegistry` 读取 `data/<命名空间>/npc/*.json`，ID 保留命名空间。定义字段为 `name`、`extends`、`visible`、`model`（`id` 或 `gecko`）、`voice`、`events.attack`、`events.interact`、`damageable`、`attributes`、`goals`、`inventory`。`extends` 逐字段继承，`attributes` 合并，`goals` 与 `inventory` 整体替换；未知字段、缺失父定义、继承环、未知实体类型、声音或属性都会让重载失败。

`NpcRegistry` 保存 `NpcTemplate` 快照与按纯文本名称建立的索引。模板包含配置、行为工厂与物品栏原型，同一配置的角色共用。`NpcParser` 使用 `RegistryOps` 与自定义物品注册表解析物品栏，槽位范围为 0 到 26。

`storyteller:character` 继承 `PathfinderMob`，实现 `InventoryCarrier` 与 `GeoEntity`。没有 `goals` 时关闭 AI、重力与物理推动，保持静止；存在 `goals` 时启用 AI 与方块碰撞，并按 `priority` 把行为安装到 `goalSelector` 或 `targetSelector`。`damageable` 为 `true` 时接受原版伤害，为 `false` 时免疫伤害。每个服务器游戏刻比较模板实例，定义变化时停止旧行为并重新安装。

角色模型可以是原版实体类型或 GeckoLib 模型。模型、名称与动画列表通过同步数据交给客户端；`CharacterRenderer` 对 GeckoLib 模型使用 `CharacterGeoRenderer`，其他模型缓存代理实体并复用原版渲染器，空模型、`minecraft:player` 与 `minecraft:mannequin` 使用 `ClientMannequin`。对白开始时 `playCharacterSpeech` 查找半径 32 格内名称匹配的最近角色，让它转向玩家、挥手并播放 `voice`。

`NpcDialogueTextRenderer` 通过 `NpcRegistry` 把说话人的纯文本名称替换成定义里的带样式名称，没有对应 NPC 时使用原文。

## NPC 行为与技能

NPC 的 `goals` 数组每项包含 `type`、`priority`、`selector`（`goal` 或 `target`）与 `args`。原版行为与 `storyteller:use_skill` 由 `NpcGoalParser` 解析；脚本行为由配置脚本通过 `StorytellerConfig.registerGoal` 注册，工厂返回包含 `canUse` 的对象与可选回调，`GoalCreationContext` 提供查询与 `createSkillController`。`storyteller:use_skill` 用状态机播放控制器中的技能。

技能定义来自 `data/<命名空间>/skill/*.json` 或 `registerSkill`，动画定义来自 `data/<命名空间>/animation/*.json`，时间轴标记为 `storyteller:emit <事件名>`。`SkillController` 保存每个动作别名的冷却与播放记录，`ScriptFunctionRunner.compileGoalCondition` 把 `when` 表达式编译为 `GoalCondition`。配置格式、可用参数与生命周期见 `docs/reference/npc-behavior.md`。

## 自定义物品

`CustomItemRegistry` 读取 `data/<命名空间>/item/*.json`，字段为 `base`、`model`、`components`。`components` 交给 `DataComponentPatch.CODEC`，键前加 `!` 删除继承的 component；完整解码在 `/st give` 时用 `RegistryOps` 完成。`CustomItemSpec.createStack` 以 `base` 物品与补丁构造 `ItemStack`，写入 `item_model` 与 `custom_data` 的 `storyteller:item` 标记，并用 `ItemStack.validateStrict` 校验。`/st give` 按最大堆叠数拆分，放不下的部分掉落在玩家附近。

六个交互组件 `storyteller:use`、`use_on_block`、`use_on_entity`、`attack_entity`、`attack_block`、`consume` 的值是 `ItemAction`。`ItemInteractionEvents` 注册五个 Fabric 回调，`cancel` 为 `true` 时返回 `SUCCESS`；`consume` 由 `LivingEntityCompleteUsingItemMixin` 触发。配方与战利品表的 `#<定义ID>` 由 `stc` 的 itemrewrite pass 展开，详见 `toolchain/AGENTS.md`。

## Mixin 与资源展开

- 通用 Mixin：`src/main/resources/storyteller.mixins.json`，包名 `io.ib67.mods.storyteller.mixin`，类登记在 `mixins` 数组。
- 客户端 Mixin：`src/client/resources/storyteller.client.mixins.json`，包名 `io.ib67.mods.storyteller.mixin.client`，类登记在 `client` 数组。

新增 Mixin 类后必须在对应 JSON 数组登记。`fabric.mod.json` 中的 `${version}`、`${minecraft_version}`、`${loader_version}`、`${geckolib_version}`、`${kotlin_loader_version}` 由 `processResources` 展开；新增占位符时同步修改 `build.gradle.kts` 的 `inputs.property` 与 `expand`。

## 编码约定

- 不写行内注释与解释性注释。`DialogParser` 顶部的 KDoc 是脚本文法说明，修改文法时同步维护。
- 辅助数据类（包括使用普通 `class` 声明的类型）在类声明上添加简短的 KDoc，说明用途与生命周期。
- 只被使用一次的字面量常量直接写在使用位置，不单独定义；包含对象构造的常量不受此限制。
- 源代码中的字符串信息统一使用英语，包括异常消息、命令提示、日志与测试数据。
- 需要监听事件的类在构造函数中接收 `EventBus` 或对应的事件对象，并在构造函数内注册回调；监听方法保持私有，外部组件只负责构造对象。

## 测试

测试位于 `src/test/kotlin`，使用 JUnit 6，通过 `gradle test` 运行。测试直接构造 Minecraft 类型与临时资源包，不使用 mock。`DialogScriptRegistry`、`NpcRegistry` 等业务注册表与状态组件都是普通类，测试各自创建实例。

## 工具链

`toolchain/` 存放对话脚本工具链：Go 编写的 `stc` 提供语言服务器、lint、build、fmt 与数据包处理管道，VS Code 扩展提供编辑器支持。工作区配置、命令、编辑器集成、日志与测试工作区的详细说明见 `toolchain/AGENTS.md`。

## 架构约束

- 玩家状态只存放在 `PlayerState` 中，全局状态只存放在 `StateManager.globalState` 中，其他位置不允许保存同一份状态。
- 业务组件使用普通类，依赖通过构造函数注入，在 `Storyteller` 初始化时创建并传递。`CommandTokenRegistry`、`TypedKeyMapCodec`、`KnownKeys` 与 `DialogScriptChecksum` 是现有的 `object`；其他位置不要新增 `object`。
- 动作执行表现为 `PlayerState` 的状态更新，保持无状态与原子化；玩家中途离线时不能依赖进程内额外状态。
- `org.graalvm.polyglot.Value` 只出现在读取或执行 JavaScript 的适配代码中：`ScriptFunctionRegistry`、`ScriptFunctionRunner`、`StorytellerConfig` 的注册入口、`ScriptGoalFactory`、`GoalCreationContext`、`SkillDefinition.fromScript`，以及实现 `ProxyObject` 与 `ProxyArray` 的类。其他 Kotlin 类型通过函数接口、数据类或普通值接收脚本结果。
