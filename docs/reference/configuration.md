# 配置

模组有两个配置文件：游戏目录下的全局配置 `config/storyteller.json`，以及数据包里的 `data/storyteller/settings.json`。前者在启动时读取，后者随数据包重载。

## 全局配置

全局配置位于 Fabric 配置目录下的 `storyteller.json`。单人游戏是客户端游戏目录里的 `config/storyteller.json`，专用服务器是服务器目录里的同名文件。

```json
{
  "announceWorld": false
}
```

| 字段 | 类型 | 缺省值 | 作用 |
| --- | --- | --- | --- |
| `announceWorld` | 布尔 | `false` | 是否创建世界广播组件 |

文件不存在时，模组在启动时创建配置文件并写入默认内容。配置在模组初始化时读取一次，修改后需要重启客户端或服务器。字段类型不匹配会让 JSON 解析抛出异常，启动失败；未知字段被忽略。

`announceWorld` 为 `true` 时，模组创建世界广播组件。广播还需要用 `/st debug` 开启调试：开启后立即发送一次，之后每 21 游戏刻发送一次；关闭调试时停止发送。消息是 UTF-8 编码的 JSON 对象：

| 字段 | 内容 |
| --- | --- |
| `type` | 固定为 `storyteller.world` |
| `worldName` | 存档名称 |
| `worldPath` | 存档根目录的绝对路径 |
| `gameVersion` | 游戏版本名称 |

消息通过 UDP 组播发往 `239.255.67.83:25585`。发送套接字绑定回环网络接口，TTL 为 0，只有同一台电脑上的程序能收到。服务器停止时关闭套接字。VS Code 扩展的 `Storyteller: Select Minecraft World` 命令读取最近 10 秒内收到的广播，把选中的世界路径写入工作区的 `.stc/overrides.json`。

## 数据包设置

`data/storyteller/settings.json` 放在 `storyteller` 命名空间下，文件名固定，由注册 ID 为 `storyteller:settings` 的重载监听器读取。

```json
{
  "defaultAudienceSelector": "@s",
  "load": ["theatre:configure"]
}
```

| 字段 | 类型 | 必填 | 作用 |
| --- | --- | --- | --- |
| `defaultAudienceSelector` | 字符串 | 文件存在时必填 | 没有写观众选择器的对白动作使用的实体选择器 |
| `load` | 字符串数组 | 可选 | 数据包加载时按顺序调用的脚本函数标识符 |

文件不存在时，模组使用 `@s` 与空的 `load`。数据包放入同名文件时，`defaultAudienceSelector` 必须写出；缺失或选择器格式错误会让整次数据包重载失败。

`load` 省略时为空数组。数组元素必须是 `<命名空间>:<导出名>` 形式的非空白字符串，不能重复；元素类型错误、出现空白项或重复项都会让重载失败。每个函数按数组顺序执行一次，收到一个 `config` 参数，用 `registerGoal` 与 `registerSkill` 注册脚本行为与技能。函数不存在或抛出异常同样让重载失败，此时继续使用上一份配置。脚本函数的写法见[脚本函数](./script-functions.md)，注册函数与技能定义见[NPC 行为与技能](./npc-behavior.md)。

设置文件在对话脚本之前加载。对话脚本解析时，没有写观众选择器的对白动作使用本次加载的 `defaultAudienceSelector`；命令动作与点击命令的选择器缺省为 `@s`。修改设置文件后需要重新加载数据包。
