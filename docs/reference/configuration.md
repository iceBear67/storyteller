# 配置

Storyteller 有两层配置：与具体世界无关的**全局配置**，以及随数据包加载的**数据包设置**。

## 全局配置：`config/storyteller.json`

- **位置**：Fabric 配置目录（`<游戏目录>/config/storyteller.json`）。
- **加载时机**：仅在模组初始化时读取一次；文件不存在时自动写入默认内容。修改配置后需要**重启客户端或服务器**。
- **反序列化规则**：使用 Gson 反序列化；字段类型不匹配时直接抛出异常令启动失败；未知字段忽略。

| 字段 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `announceWorld` | `boolean` | `false` | 为 `true` 时创建 `WorldAnnouncementBroadcaster`。 |

### 世界发现广播协议

仅当 `announceWorld: true` **且** `/st debug` 开启时发送广播（开启调试瞬间发 1 次，此后每 21 游戏刻发 1 次；关闭调试停止发送；停服关闭套接字）：

- **目标地址**：UDP 组播 `239.255.67.83:25585`，绑定回环接口，TTL = `0`（仅本机可见）。
- **载荷格式（UTF-8 JSON）**：
  ```json
  {
    "type": "storyteller.world",
    "worldName": "MyTestWorld",
    "worldPath": "/abs/path/to/saves/MyTestWorld",
    "gameVersion": "26.3"
  }
  ```
- **用途**：供 VS Code 扩展命令 `Storyteller: Select Minecraft World` 监听最近 10 秒的广播，并将选中的路径写入工作区 `.stc/overrides.json`。

---

## 数据包设置：`data/storyteller/settings.json`

- **重载监听器**：`storyteller:settings`（安装顺序早于 `storyteller:settings_load` 与 `storyteller:dialog_scripts`）。
- **文件不存在时的默认值**：`defaultAudienceSelector: "@s"`，`load: []`。

当文件存在时，支持以下字段：

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `defaultAudienceSelector` | `string` | **是** | 未显式写观众选择器的对白动作所使用的默认选择器（不影响命令动作与点击命令，后两者默认恒为 `@s`）。缺失或选择器语法错误会导致重载失败。 |
| `load` | `string[]` | 否（默认 `[]`） | 数据包加载时按顺序同步调用的配置脚本函数列表，元素格式 `<命名空间>:<导出名>`。 |

### `load` 配置脚本规则

由 `StorytellerConfigLoader`（监听器 ID：`storyteller:settings_load`）在 `storyteller:settings` 与 `storyteller:script_functions` 之后、`storyteller:npc_specs` 之前执行：

- 数组中元素不可为空白或重复。
- 按声明顺序同步调用每个函数，仅传入 1 个参数 `config`（[StorytellerConfig.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/settings/StorytellerConfig.kt)），提供 `registerGoal` 与 `registerSkill` 方法。
- 返回值被忽略（不等待 Promise）。
- 类型错误、元素空白/重复、函数不存在、或函数抛出异常均会导致本次重载失败并沿用旧配置。
