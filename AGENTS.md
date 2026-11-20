# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概况

Fabric 模组，使用 Kotlin 编写，目标 Minecraft 26.3。模组实现由数据包脚本驱动的对话系统：解析对话脚本，按游戏刻顺序执行对白与命令，并把玩家进度保存到世界存档。构建系统为 Gradle Kotlin DSL，配合 Fabric Loom 插件。

## 构建与运行

仓库里只有 `gradle/wrapper/gradle-wrapper.properties`，没有 wrapper jar，直接使用 sdkman 提供的 Gradle：

```bash
export JAVA_HOME=~/.sdkman/candidates/java/25.0.1-amzn
export PATH=$JAVA_HOME/bin:~/.sdkman/candidates/gradle/current/bin:$PATH

gradle build          # 编译并打包，产物在 build/libs
gradle runClient      # 启动开发客户端
gradle runServer      # 启动开发服务器
gradle compileKotlin  # 只编译 Kotlin 源码
gradle remapJar       # 生成可分发的中介名 jar
```

`build.gradle.kts` 指定 Java 25 工具链，编译前必须把 `JAVA_HOME` 指向 Java 25，否则工具链解析失败。测试使用 JUnit 6，通过 `gradle test` 运行。

条件表达式由 GraalJS 求值。`build.gradle.kts` 里的 `graalJsModules` 列出需要引入的 GraalJS 模块，版本统一由 `graalJsVersion` 指定；这些模块同时通过 `include` 打进模组 jar，升级时必须保持所有模块版本一致。

## 版本配置

Minecraft、Fabric 相关版本全部集中在 `gradle.properties`：`minecraft_version`、`loader_version`、`kotlin_loader_version`、`fabric_version`。

两处版本需要同步修改：

- `build.gradle.kts` 里 Kotlin 插件版本为 2.4.21，`kotlin_loader_version` 必须以 `+kotlin.2.4.21` 结尾，两者不一致时语言层会在启动时拒绝加载。
- 升级 Fabric 版本时，按 https://modmuss50.me/fabric.html 的对应关系同时更新上述四个属性。

## 源集与包结构

`loom { splitEnvironmentSourceSets() }` 把代码分成两个源集，二者在 `loom.mods` 中共同注册为模组 `storyteller`：

- `src/main`：通用代码，服务端与客户端都会加载。入口类 `io.ib67.mods.storyteller.Storyteller` 实现 `ModInitializer`。
- `src/client`：仅客户端代码。入口类 `io.ib67.mods.storyteller.client.StorytellerClient` 实现 `ClientModInitializer`，为触发实体注册 `NoopRenderer`，为 `Character` 注册 `CharacterRenderer`。

入口点在 `src/main/resources/fabric.mod.json` 的 `entrypoints` 中声明。通用代码不能引用客户端源集里的类，客户端源集可以引用通用源集。

`src/main/kotlin/io/ib67/mods/storyteller` 下的包：

- `dialog`：对话模型（`Action`、`Dialog`、`DialogScript`）、`DialogParser` 与 `DialogScriptRegistry`。
- `dialog/runner`：条件求值、动作渲染与命令执行。
- `commands`：`/st` 与 `/state` 根命令、脚本命令、点击命令入口、`DialogRefArgument`、`ScriptFunctionArgument`、`CustomItemArgument` 与 `StateSelectorOptions`。
- `dialog/session`：对话 frame、`DialogDirector`、按游戏刻推进的对话会话与 `ActionTickEvent`。
- `entity`：三种触发实体、`Character` 实体与事件处理。
- `item`：自定义物品定义、`CustomItemRegistry` 与物品构造。
- `npc`：NPC 定义解析、`NpcRegistry`、角色说话反馈。
- `script`：数据包 JavaScript 脚本函数的注册、执行与状态视图。
- `state`：玩家状态与全局状态的加载、保存。
- `util`：`TypedKey`、`TypedKeyMap` 与 `EventPublishingMap`。
- 根包：入口 `Storyteller`、`ActionEvents.kt` 中的 `renderDialogue` 与 `playCharacterSpeech`、`KnownKeys`、`DebugToggleEvent`。

## 对话脚本

`Storyteller` 在初始化时创建 `DialogScriptRegistry` 实例，并在 `onInitialize` 把它注册为服务端数据包的重载监听器，注册 ID 为 `storyteller:dialog_scripts`。脚本从 `data/<命名空间>/dialog/` 下读取 `.txt` 文件，可以放在子目录。脚本 ID 是文件路径相对于 `dialog/` 去掉扩展名的部分，例如 `data/storyteller/dialog/chapter/one.txt` 的 ID 是 `chapter/one`，命名空间不参与 ID。不同命名空间产生相同 ID 时加载失败。

脚本文件的完整文法写在 `DialogParser` 的 KDoc 中，修改解析行为时必须同步更新该说明与 `DialogParserTest`。一个 `DialogScript` 包含一个默认对话与若干子对话，分界线 `--- 名称` 划分章节，第一个分界线之前的动作属于默认对话。

`DialogParser` 返回原始解析结果：命令动作与点击命令都带有 `CommandInvocation.Raw`。`DialogScriptRegistry` 安装脚本表时按优先级从高到低执行 `DialogScriptPass`：`WaitActionPass` 处理 `wait` 拆分与 `return` 截断，`CommandTokenPass` 把原始命令调用替换成 `CommandInvocation.Tokenized`。

`CommandTokenRegistry` 是全局查表，保存 token 到 `CommandCall` 的映射。token 由选择器与命令序列计算。`Storyteller` 初始化时调用 `CommandTokenRegistry.bind(dialogScripts.reloadEvent)` 完成订阅，事件触发时它清空自己的快照；`DialogScriptRegistry` 在事件之后安装新的 token 表。

## JavaScript 脚本函数

`ScriptFunctionRegistry` 是服务端数据包重载监听器，注册 ID 为 `storyteller:script_functions`。它读取 `data/<命名空间>/scripts/` 下的 `.mjs` 文件，允许子目录。每个文件是一个 ES 模块，用 `export function` 导出函数；函数 ID 为 `<数据包命名空间>:<导出名>`，同一命名空间内重复的函数 ID 会让重载失败，不同命名空间可以同名。模块只能导出函数，默认导出、非函数导出与没有导出的模块都会让重载失败，`import` 不受支持。准备阶段用临时 GraalJS `Context` 求值模块并读取导出表，提交阶段替换 `@Volatile` 快照。导出函数收到一个参数对象，用解构模式取出 `player`、`global`、`view`、`param`、`ctx`。模块顶层代码在加载时求值一次，运行器在第一次调用模块函数时再次求值；顶层声明的变量由模块内全部函数共享。

`ScriptFunctionRunner` 持有一个 GraalJS `Context`，只允许在服务器线程使用，按模块 `Source` 缓存求值后的导出表，`Source` 实例变化时重新求值。`/st run <命名空间>:<函数名> [<参数>]` 在 `StorytellerCommands` 的 `st` 命令树下注册，参数是 NBT 复合标签。`player` 是执行玩家的状态视图，命令来源不是玩家时为 `null`；`global` 是全局状态；`view` 是两者合并后的只读视图，玩家同名键优先，并包含 frame 派生变量与 `global` 映射。`player` 与 `global` 可写，嵌套容器使用写回代理；`player` 拒绝写入内部键与 frame 派生变量；`view` 的任意层级拒绝写入。`param` 是只读的 NBT 视图。`ctx` 是只读 `ProxyObject`，包含 `source`、`player`、`server`、`scriptId`。脚本返回数字时作为命令结果，返回布尔值时转换为 `1` 或 `0`，不返回值时结果为 `1`。

所有脚本共用一个 JavaScript 全局对象，跨调用的进度写进 `player` 与 `global`。脚本没有超时，无限循环会阻塞服务器线程。

## 状态与存档

`TypedKeyMap` 通过委托底层 Map 实现 `Map<String, Any>` 的读取接口，并提供按名称读写类型化值的方法；底层存储由构造参数传入 `MutableMap`，默认使用 `LinkedHashMap`。需要监听变更时，把 `EventPublishingMap` 包装在普通 `HashMap` 外作为底层存储传入；它通过构造函数接收一个 Fabric `Event<MapChangeListener<K, V>>`，在写入、删除、清空完成后调用该事件发布 `MapChangeEvent`。`TypedKey` 是类型化的键，类型转换由构造参数传入的闭包完成，默认闭包把底层 Map 里的 `Any` 强制转换为目标类型；`TypedKey.ofLong` 提供一个把任意 `Number` 转成 `Long` 的键。`dirty`、`markClean()` 与 `markDirty()` 留在 `TypedKeyMap` 上，供存档判断使用。`PlayerState` 继承 `TypedKeyMap`，用 `KnownKeys.DIALOG_STACK` 保存 `DialogFrame` 列表，用 `KnownKeys.DIALOG_SCRIPT_CHECKSUM` 保存玩家使用的脚本校验和，用 `KnownKeys.DIALOG_SUSPENDED` 保存挂起标记，并通过 `currentFrame` 暴露顶层 frame。新增会话字段时修改 `DialogFrame` 与 `DialogFrameCodec`；其他玩家状态字段仍先在 `KnownKeys` 注册，再在 `PlayerState` 上添加属性。`DialogScript.resolve` 按对话 ID 解析出默认对话或子对话。`StateView` 以 `PlayerState` 与全局状态为数据源，提供实时只读的合并读取；`get` 与 `containsKey` 直接处理 frame 派生变量、内部键过滤与 `global` 映射，`entries` 惰性枚举键名。

`StateManager` 持有全部玩家状态与全局状态。服务器启动时加载全局状态，玩家状态在玩家加入时加载；服务器保存、服务器停止与玩家断开时写入 NBT：

- 玩家状态：世界存档 `data/storyteller/players/<uuid>.nbt`。
- 全局状态：世界存档 `data/storyteller/global.nbt`。

`TypedKeyMapCodec` 负责值与 NBT 的相互转换，支持布尔、各种数值、字符串、列表、字符串键映射与 `DialogFrame`，嵌套值同样支持。`DialogFrameCodec` 负责单个 frame 的字段编码。写入时先写临时文件，再原子替换目标文件；只有标记为 dirty 的状态才会保存。玩家离线时的进度必须全部来自 `PlayerState` 中的字段，不能在进程内保存会话状态。

玩家加入时比较 `PlayerState.dialogScriptChecksum` 与对话脚本注册表实例的 `scriptsChecksum`。不一致时清空 frame 列表、清空挂起标记并写入当前校验和；一致时保留 frame 与挂起标记。`/st reset` 清空执行玩家的 frame 列表、挂起标记与 `CommandTokenRegistry` 里的允许集合，并写入当前校验和。

## 动作执行

`Storyteller` 在初始化时创建全部组件，并通过构造函数注入依赖。`DialogDirector` 管理每个玩家的 `DialogFrame` 列表：每个对话进入时压入一个 frame，动作耗尽时弹出并恢复下层 frame。`pushDialog` 接受 `allowedContinuation`；列表非空时只能进入列表中的 `DialogRef`。`DialogSessionRunner` 每个游戏刻只处理顶层 frame，检查 `nextActionTick` 后按动作类型推进，执行结束后按对象身份更新原来的 frame。

`DialogSessionRunner` 在动作开始的那个游戏刻统一判断 `Action.condition`，条件不通过时结束本次动作，通过时触发 `ActionTickEvent`，随后按动作类型推进。对白动作等待显示时长，显示时长为基础 20 游戏刻，加上人物名称与字面文本的长度，最多 200 游戏刻。命令动作每个游戏刻执行一条命令。分界线不会被执行。`ActionTickEvent` 在每个动作游戏刻触发，监听器通过 `ticksSinceAction` 区分动作开始与后续推进。

动作渲染由 `ActionRenderer` 接口负责。`SimpleDialogueTextRenderer` 只处理对白动作，按人物名称分配颜色，正文为白色，没有人物时正文为灰色；`NpcDialogueTextRenderer` 继承它，通过 `NpcRegistry` 把说话人名称替换成 NPC 定义里的带样式名称；`DebugActionRenderer` 包裹另一个实现；对白动作只有带条件、点击命令、颜色代码或内联命令时才在下一行追加灰色调试文本，命令与等待动作始终追加。

`Storyteller` 把顶层方法 `renderDialogue` 注册到 `ActionTickEvent`，渲染与发送逻辑不放在 `DialogSessionRunner` 内。`/st debug` 切换全局调试状态，需要游戏管理员权限。`DebugToggleEvent` 把新状态通知给注册的组件；调试状态开启时，`renderDialogue` 使用 `DebugActionRenderer` 渲染动作。`/st debug dump` 打印执行玩家的玩家状态，`dump global` 与 `dump frame` 分别打印全局状态与当前 frame。每个 `键=值` 条目按每行最多 50 字符排版，键为白色，值为灰色。`/st debug trace` 按 frame 列表顺序打印执行玩家的全部 frame，每行包含序号、脚本 ID、对话 ID、动作下标与已执行游戏刻。`/st debug suspend` 切换执行玩家的挂起标记。

`/state` 下 `set`、`get`、`del`、`add`、`sub`、`size` 的键名参数会补全对应状态里已有的键；`global` 分支补全全局状态，其他分支补全玩家状态。`set` 写入标量字面量；`add` 在数字上相加、在列表末尾追加元素，键名不存在时创建列表；`sub` 在数字上相减、从列表删除第一个匹配元素；`size` 读取列表大小。`get` 与 `size` 不要求管理员权限，其余状态命令需要管理员权限。

条件求值错误由 `ScriptConditionEvaluator` 包装为 `ConditionEvaluationException`。`DialogSessionRunner` 在动作执行处捕获，设置 `PlayerState.dialogSuspended`，记录 error 日志；调试模式开启时向全部玩家广播。挂起的玩家不再推进对话，直到手动切换、`/st reset` 或脚本校验和变化。

`check <表达式>` 是脚本命令之一。表达式结果为 falsy 值时命令失败，同一条命令序列里后续命令不再执行，通常放在序列开头作为前提条件。表达式变量与动作条件相同。

`DialogDirector` 压入 frame 时从全局状态的 `dialogIntervalTicks` 键读取动作间隔，键不存在时使用 1 游戏刻。该键由 `InternalStateListeners.kt` 中的 guard 监听写入，`StateManager` 在初始化时安装：小数取整、负数按 0 处理、非数值删除该键，服务器启动加载存档时同样生效。间隔写入顶层 frame，当前对话的后续动作一直使用这个值；不同对话压入时读取各自当时的全局值，因此可以有不同速度。

条件由 `ScriptConditionEvaluator` 使用 GraalJS 求值。变量来自 `StateManager.view(player)` 的合并结果，包含玩家状态、全局状态、frame 派生变量与名为 `global` 的全局状态映射。表达式必须返回布尔值，其他结果会抛出异常。编译后的表达式按源码缓存。

`StateSelectorOptions` 在 `Storyteller` 初始化时向原版实体选择器注册三个字段：`st_key` 匹配玩家状态里存在的键，`st_value` 按状态值的 `toString()` 结果比较字面量，`st_predicate` 使用 `ScriptConditionEvaluator` 求值条件表达式。`st_value` 必须写在同一个选择器里的 `st_key` 之后；`st_key` 拒绝内部状态键。三个字段只匹配玩家，非玩家实体一律不匹配。

`CommandTokenPass` 把命令动作的选择器与命令序列注册到 `CommandTokenRegistry`，动作只保留 token。对白文本的点击事件设置为执行 `st run_action <token>`。玩家点击文本后，`ActionCommands` 用 token 取回选择器与命令序列并执行。每个玩家对同一个点击命令 token 只能成功使用一次；每次把带点击事件的对白文本发送给接收者时清除这些玩家的已用状态，脚本重载事件触发时清空已用 token 集合。命令序列以 `repeatable` 开头时，`CommandTokenPass` 去掉修饰符并注册可重复使用的 token。`repeatable` 只允许出现在点击命令里。独立命令动作也会生成 token，但它的 token 由 `DialogSessionRunner` 查表执行，不经过 `run_action`，不消耗已用状态。`CommandTokenRegistry` 按玩家维护允许使用的点击 token 集合，`ActionCommands` 的 `checkCommandScope` 校验 token 是否在这个集合里。`DialogSessionRunner` 在对白动作开始时把点击 token 记入 frame 的 `poppedCommands`，同时加入玩家的允许集合。发送带点击事件的对白文本时，全部接收者也会加入允许集合。`DialogDirector` 压入对话时用新 frame 的 `poppedCommands` 替换允许集合，新对话开始时这个列表通常为空；弹出对话时用下层 frame 的 `poppedCommands` 替换，弹出最后一层时保留结束对话的 token，因此结尾的对白文本不需要额外 `wait` 也能继续点击。命令语法错误始终转换为玩家消息或内联文本，不受这个开关影响。

`DialogScriptRegistry` 用内容校验和标识脚本版本。`DialogScriptChecksum` 将解析后的脚本表规范化为字节流并计算 SHA-256。`apply` 构建包含脚本、点击 token 与校验和的不可变快照，替换快照后触发 `DialogScriptReloadEvent(previous, current)`。`StateManager` 订阅该事件，前后校验和不同时清空在线玩家的 frame 并写入新校验和；离线玩家在加入时处理，校验和一致时保留 frame。

`DialogFrame` 不保存版本字段。`DialogDirector.currentFrame` 只返回顶层 frame，不做版本比较与对话存在性检查；版本由加入与重载两个入口保证。校验和不会进入 `StateManager.view(player)`，也不能通过 `set`、`get`、`del`、`add`、`sub`、`size` 访问。

## 触发实体

模组注册三个不显示外观的实体，用原版 `/summon` 加 NBT 生成，事件发生时以触发玩家为执行者运行命令。命令通过 `CommandExecutor.run(player, "@s", command)` 执行，权限等级与对话脚本一致；空字符串不执行。裸写的 `goto`、`expect`、`check`、`return` 会被规范化为 `st` 前缀命令，裸写的 `set`、`get`、`del`、`add`、`sub`、`size` 会被规范化为 `state` 前缀命令；进入对话使用 `goto <脚本>:<对话>`。

- `storyteller:collision_trigger`：NBT 字段 `x1`、`y1`、`z1`、`x2`、`y2`、`z2` 是相对实体位置的两个角点偏移，`enter` 与 `leave` 是进入、离开区域时运行的命令。实体每个游戏刻用玩家包围盒与区域求交，非旁观玩家进入时运行一次 `enter`，离开时运行一次 `leave`。区域内的玩家 UUID 集合只保存在内存中，实体重新加载后仍在区域内的玩家会再次收到 `enter`；玩家断线时不运行 `leave`。
- `storyteller:interact_trigger`：NBT 字段 `runAttack` 与 `runInteract`。服务端在 `UseEntityCallback` 与 `AttackEntityCallback` 中处理，跳过旁观玩家并检查原版交互距离，交互与攻击都会阻止原版处理，实体不受伤。
- `storyteller:block_trigger`：NBT 字段 `runPlace` 与 `runBreak`，方块位置取实体的 `blockPosition()`。破坏事件在方块移除后运行 `runBreak`；放置事件只处理手持 `BlockItem` 的情况，方块类型发生变化且新方块对应该物品时，在服务器任务队列中运行 `runPlace`。

实体类型在 `Storyteller.onInitialize` 中注册，事件监听由 `Storyteller.init` 构造的 `TriggerEvents` 注册。客户端在 `StorytellerClient` 中为三个实体类型注册 `NoopRenderer`，为 `Character` 注册 `CharacterRenderer`。

`/st debug` 切换调试状态时，`DebugToggleEvent` 通知 `DebugStateBroadcaster`，后者通过 `DebugStatePayload` 把新状态发给全部玩家，玩家加入时也会收到当前状态。客户端把状态保存在 `DebugState` 中。`TriggerDebugRenderer` 在 `LevelRenderEvents.BEFORE_GIZMOS` 中按 `DebugState` 绘制线框：碰撞区域、交互实体包围盒、方块位置与 `Character` 包围盒使用不同颜色，渲染不再依赖实体自己的同步字段。

`TriggerEvents` 仍然把 `debugMode` 写进已加载的触发实体，供服务端 `isPickable` 与调试棒交互使用；新加载的触发实体在构造时读取当时的调试状态，所以未加载区块中的实体在加载后也能得到正确状态。`CollisionTrigger` 与 `BlockTrigger` 的 `isPickable` 只在 `debugMode` 为真时返回真，调试状态下可以用调试棒选中。玩家手持调试棒与触发实体交互时，`TriggerEvents` 把实体属性发到聊天栏；`BlockTrigger` 也可以直接对所在方块使用调试棒查看属性。

`CharacterRenderer` 在 `DebugState` 开启时给代理渲染状态写入 `outlineColor`，代理模型会走原版实体轮廓通道，得到类似发光效果的轮廓；同时 `TriggerDebugRenderer` 给角色画琥珀色包围盒。调试状态不写进 `Character` 的实体数据，未加载区块中的角色不受影响。

## NPC 系统

`NpcRegistry` 是服务端数据包重载监听器，注册 ID 为 `storyteller:npc_specs`。它读取 `data/<命名空间>/npc/` 下的 `.json` 文件，允许子目录；NPC ID 使用完整命名空间标识，例如 `data/mypack/npc/elder.json` 的 ID 是 `mypack:elder`。定义字段为 `name`、`extends`、`visible`、`model.id`、`voice`、`events.attack`、`events.interact`，所有字段可选。`visible` 默认 `true`，`model` 为空时使用 mannequin，`voice` 默认 `minecraft:entity.villager.ambient`，事件命令默认空字符串。

`extends` 逐字段继承父定义，子定义出现的字段覆盖父定义。父定义缺失、继承形成环、未知字段、未知实体类型、未知声音事件都会让重载失败。名称使用 `&` 或 `§` 格式代码，解析后同时保存带样式 `Component` 与去除样式后的纯文本。多个定义可以共享去除样式后的名称，`NpcRegistry` 按 ID 排序保留第一个用于对白名称解析。

`NpcDialogueTextRenderer` 通过 `NpcRegistry` 把说话人的纯文本名称替换成定义里的带样式名称，仍然保留自动分配的说话人颜色。对白说话人没有对应 NPC 时使用原文。

`storyteller:character` 实体继承 `Mob`，关闭 AI、重力与物理推动，保持静止，设为持久存在，可以被选中，不接受伤害。NBT 字段 `npc` 保存 NPC ID，`customName` 使用原版字段。实体每个游戏刻重新读取 NPC 定义，定义实例变化时更新同步的模型 ID 与可见状态。有效名称优先取 `customName`，否则取定义里的名称。`CharacterEvents` 在交互与攻击时执行定义里的 `interact`、`attack` 命令，以玩家为执行者，并阻止原版交互与伤害。

顶层方法 `playCharacterSpeech` 监听 `ActionTickEvent`，在对白动作开始的那个游戏刻查找执行玩家半径 32 格内名称匹配的角色，选择最近的一个，让它转向玩家、挥动主手并在自身位置播放 `voice`。模型通过同步的实体类型 ID 交给客户端；`CharacterRenderer` 按模型缓存一个代理实体，把角色位置、朝向与挥手状态复制给它，再用原实体渲染器提交模型。空模型与 `minecraft:player` 使用 `ClientMannequin`。

## 自定义物品

`CustomItemRegistry` 是服务端数据包重载监听器，注册 ID 为 `storyteller:item_specs`。它读取 `data/<命名空间>/item/` 下的 `.json` 文件，允许子目录；物品定义 ID 使用完整命名空间标识，例如 `data/mypack/item/elder_staff.json` 的 ID 是 `mypack:elder_staff`。

定义字段：

- `base`：必填，已注册的非空气物品 ID，用来继承默认 component。
- `model`：必填，物品模型 ID，客户端资源包需要在 `assets/<命名空间>/items/<路径>.json` 提供对应模型。
- `components`：可选，JSON 对象，键为 component ID，值按该 component 的 codec 解析。键前加 `!` 且值为 `{}` 删除继承来的 component。`minecraft:item_model` 不允许写在这里，模型由 `model` 字段决定。

`DataComponentPatch.CODEC` 与原版战利品表 `minecraft:set_components` 使用同一个 codec，因此 `components` 直接使用 JSON 对象。加载阶段校验 JSON 结构、`base`、component 键与重复 ID；component 的值可能引用动态注册表，完整解码在 `/st give` 时用 `RegistryOps` 完成，失败时命令直接报错。

物品直接使用 `base` 对应的物品类型。构造物品时以 `base` 的默认 component 为底，叠加定义补丁，写入 `item_model`，并在 `custom_data` 的 `storyteller:item` 键写入定义 ID。定义重载只影响之后给出的物品，已经存在的物品保留原 component。

`/st give <目标> <物品> [数量]` 需要游戏管理员权限，使用原版实体选择器，按物品最大堆叠数拆分，放不下的部分掉落在玩家附近。物品定义 ID 补全由 `CustomItemArgument` 提供。

模组注册六个交互命令组件：`storyteller:use`、`storyteller:use_on_block`、`storyteller:use_on_entity`、`storyteller:attack_entity`、`storyteller:attack_block`、`storyteller:consume`。值都是 `ItemAction`，字段为 `commands` 与 `cancel`。`commands` 按分号拆分，`\;` 表示字面分号，空字符串不运行命令；`cancel` 默认 `false`，为 `true` 时命令执行后阻止对应原版交互。`ItemInteractionEvents` 注册五个 Fabric 回调，并在 `TriggerEvents` 与 `CharacterEvents` 之前构造；`cancel` 为 `true` 时返回 `SUCCESS`，会停止后续监听器。`consume` 由 `LivingEntityCompleteUsingItemMixin` 在 `LivingEntity.completeUsingItem` 的 HEAD 触发，通过静态 `ItemConsumeEvent` 通知 `ItemInteractionEvents`；返回 `true` 时调用 `stopUsingItem()` 并取消原版方法，物品不会被消耗。命令通过 `CommandExecutor.run(player, "@s", commands)` 执行，与触发实体一致。

配方与战利品表通过 `#<定义ID>` 引用自定义物品，由 `stc build` 的 `itemrewrite` pass 展开。配方原料改写为 Fabric 的 `fabric:custom_data` 原料，按 `base` 与 `custom_data` 里的 `storyteller:item` 标记匹配；备选数组改写为 `fabric:any`。配方 `result` 与战利品表物品条目改写为 `base` 物品 ID 加完整组件补丁；战利品表 `minecraft:item` 条目在 `modifier` 最前面插入 `minecraft:set_components`，`minecraft:tag` 条目转换为其引用的物品条目。产出引用未知定义会让构建失败。

## Mixin 配置

- 通用 Mixin：`src/main/resources/storyteller.mixins.json`，包名为 `io.ib67.mods.storyteller.mixin`，类登记在 `mixins` 数组。
- 客户端 Mixin：`src/client/resources/storyteller.client.mixins.json`，包名为 `io.ib67.mods.storyteller.mixin.client`，类登记在 `client` 数组。

两边的 `injectors.defaultRequire` 都是 1，`overwrites.requireAnnotations` 都是 true。新增 Mixin 类后必须在对应的 JSON 数组里登记，否则不会生效。

## 资源展开

`fabric.mod.json` 中的 `${version}`、`${minecraft_version}`、`${loader_version}`、`${kotlin_loader_version}` 由 `processResources` 任务展开。在 `fabric.mod.json` 中新增占位符时，需要同步在 `build.gradle.kts` 的 `inputs.property` 与 `expand` 中补上对应属性。

## 编码约定

- 不写行内注释与解释性注释。`DialogParser` 顶部的 KDoc 是脚本文法说明，修改文法时同步维护。
- 辅助数据类（包括使用普通 `class` 声明的类型）应在类声明上添加简短的 KDoc，说明用途和生命周期。例如，说明实例在何时创建、由哪些对象共享，或在何时替换。
- 只被使用一次的字面量常量直接写在使用位置，不单独定义；包含对象构造的常量不受此限制。
- 源代码中的字符串信息统一使用英语，包括异常消息、命令提示、日志与测试数据。
- 需要监听事件的类在构造函数中接收对应的事件对象，并在构造函数内自行注册回调，监听方法保持私有。外部组件只负责构造对象，不得代替对象注册事件监听，也不得在类上公开专供外部调用的监听方法。

## 测试

测试位于 `src/test/kotlin`，使用 JUnit 6，通过 `gradle test` 运行。测试直接构造 Minecraft 类型与临时资源包，不使用 mock。

`DialogScriptRegistry` 是普通类，测试各自创建实例，脚本 ID 只需在单个实例内唯一。

## 工具链

`toolchain/` 存放对话脚本工具链：Go 编写的 `stc`（语言服务器、lint、build、fmt）与 VS Code 扩展。工作区配置、命令、编辑器集成、日志与测试工作区的详细说明见 `toolchain/CLAUDE.md`。

## 架构约束

- 玩家状态只存放在 `PlayerState` 中，全局状态只存放在 `StateManager.globalState` 中，其他位置不允许再保存同一份状态。
- 业务组件使用普通类，依赖通过构造函数注入，在 `Storyteller` 初始化时创建并传递。`CommandTokenRegistry` 与 `TypedKeyMapCodec` 是全局查表，以 `object` 形式存在；其他位置不要新增 `object`。
- 动作执行表现为 `PlayerState` 的状态更新，保持无状态与原子化；玩家中途离线时不能依赖进程内额外状态。
- `org.graalvm.polyglot.Value` 只允许出现在读取或执行 JavaScript 的代码里：`StorytellerConfig` 接收 `registerGoal` 与 `registerSkill` 参数的入口、`ScriptGoalFactory` 创建行为实例的代码、`SkillDefinition.fromScript`，以及实现 `ProxyObject` 与 `ProxyArray` 的类。其他 Kotlin 类型通过函数接口、数据类或普通值接收脚本结果，字段和方法签名中不出现 `Value`。
