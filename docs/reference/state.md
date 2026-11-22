# 状态、存档与校验和

## 存档路径与读写时机

Storyteller 将状态以 NBT 文件保存在当前世界存档中：

- **玩家状态**（含普通状态键、Frame 栈 `dialogStack`、校验和 `dialogScriptChecksum` 与挂起标记 `dialogSuspended`）：
  `<世界存档>/data/storyteller/players/<玩家UUID>.nbt`
- **全局状态**：
  `<世界存档>/data/storyteller/global.nbt`

### 加载与持久化规则

- **加载**：服务器启动时加载全局状态；玩家加入（或首次访问其状态）时加载玩家状态。
- **写入**：世界保存、服务器停止、玩家断开连接时触发；**仅 dirty 状态会写盘**。
- **原子替换**：写盘时先写入临时文件，再原子替换目标文件。
- **损坏处理**：若 NBT 文件损坏无法解码，直接抛出异常（阻止服务器启动或玩家加入），需手动修复或删除损坏文件。

## 内置全局键：`dialogIntervalTicks`

- 位于全局状态中，控制新压入 Frame 的默认动作间隔刻数，默认为 `1`。
- 写入校验监听由 [InternalStateListeners.kt](https://github.com/iceBear67/storyteller/blob/master/src/main/kotlin/io/ib67/mods/storyteller/state/InternalStateListeners.kt) 处理：
  - 写入小数时自动取整；
  - 写入负数时按 `0` 处理；
  - 写入非数值时自动删除该键（回退默认 `1`）。
  - **边界注意**：当该键不存在时执行 `state add global dialogIntervalTicks 5`，会先创建单元素列表 `[5]`，随即被非数值校验删除，仍保持默认 `1`。应使用 `state set global dialogIntervalTicks 5`。

## 脚本校验和（Checksum）

`DialogScriptChecksum` 对整套对话脚本计算 64 位十六进制 SHA-256 校验和，输入包含：

1. 内部格式版本号；
2. 按脚本 ID 排序后的全部脚本（每份脚本含默认对话与按名称排序后的全部子对话）。

- **不影响校验和的内容**：注释行与空行。
- **会改变校验和的内容**：任意一个脚本的 ID、子对话名、动作、条件、对白文本、命令或模组升级导致格式版本变化。

## 状态迁移矩阵（重载 / 加入 / 重置）

| 事件 | 校验和是否变化 | Frame 栈 | 挂起标记 | 点击允许集合 | 普通状态键 |
| --- | --- | --- | --- | --- | --- |
| `/reload` 成功 | 未变化 | 保留 | 保留 | 保留（已用记录清空） | **保留** |
| `/reload` 成功 | 变化 | 清空，写新校验和 | 清除 | 清空 | **保留** |
| 玩家加入游戏 | 与存档一致 | 保留（从上次剩余刻继续，当前对白不重发） | 保留 | 内存空（若重启过） | **保留** |
| 玩家加入游戏 | 与存档不一致 | 清空，写新校验和 | 清除 | 空 | **保留** |
| `/st reset` | — | 清空，写当前校验和 | 清除 | 清空 | **保留** |
