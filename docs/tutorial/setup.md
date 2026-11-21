# 安装与第一段对话

这一章从零开始：安装模组与编辑器扩展，建一个最小的数据包，写三行对白，然后在游戏里看着它按游戏刻依次显示。

## 安装模组

Storyteller 运行在 Fabric 上。准备一台 Minecraft 26.3 的客户端或服务器，装好 Fabric 加载器，然后在 `mods/` 文件夹放入四个 jar：

- **storyteller**：本模组，从发布页下载；
- **Fabric API**：Fabric 的基础 API 库；
- **Fabric Language Kotlin**：Kotlin 语言支持，Storyteller 用它编写；
- **GeckoLib 5.5.7 或更高版本**：角色模型与动画依赖，客户端与服务端都需要安装。

四个文件都放在 `mods/` 下即可，版本以发布页标注的为准。

## 安装 VS Code 扩展

在 VS Code 里安装 Storyteller Dialog LSP 扩展。装好之后，凡是放在 `data/*/dialog/` 下的 `.txt` 文件都会被识别成对话脚本。语法高亮由扩展自带，错误诊断、自动补全与文档格式化需要 `stc`：把可执行文件放进 `PATH`，或者在 VS Code 设置里把 `storyteller.stcPath` 指向它。找不到 `stc` 时扩展会弹出错误提示，只有语法高亮可用。后续章节的脚本全部用 VS Code 编写。

## 建数据包

Storyteller 的对话脚本放在数据包里。单人游戏打开你的存档文件夹，进入 `datapacks/`；专用服务器的数据包放在 `<服务器目录>/<level-name>/datapacks/`，`level-name` 来自 `server.properties`，默认是 `world`，也就是 `<服务器目录>/world/datapacks/`。进入服务器时只读取服务器世界目录下的数据包。在 `datapacks/` 里新建一个文件夹作为数据包，结构如下：

```
saves/<你的世界>/datapacks/
└── village/
    ├── pack.mcmeta
    └── data/
        └── village/
            └── dialog/
                └── intro.txt
```

`pack.mcmeta` 是数据包的元数据文件，内容如下：

```json
{
  "pack": {
    "pack_format": 121,
    "description": "村庄任务"
  }
}
```

`intro.txt` 是第一个对话脚本，先写三行对白：

```text
Bob: 欢迎来到灰松村。
Bob: 村口的路不好走，慢点走。
Bob: 要是有空，来东边找我，有事情要拜托你。
```

每行对白以「人物名称:」开头，冒号前是人物名称，冒号后是正文。不带人物名称的行会作为旁白显示，样式在下一章调整。解析器按第一个半角冒号分隔人物与正文，冒号没有转义写法，所以旁白行不要包含半角冒号，需要显示冒号时改用全角冒号；以半角冒号开头会让人物名称为空并导致加载失败。行首的 `#`、`---`、`(`、`[` 分别表示注释、分界线、条件与命令动作，旁白不能以 `(` 或 `[` 开头，`#` 写成 `\#`，`---` 没有转义写法。

## 在游戏里播放

进入游戏（或进入服务器），执行：

```text
/reload
```

`/reload` 与 `goto` 都需要游戏管理员权限（权限等级 2）。单人世界要在创建时开启作弊，或者在对局中通过「对局域网开放」临时允许作弊。`/reload` 会重新加载全部数据包。没有报错就说明脚本已经加载。然后用管理员账号执行：

```text
/st goto intro:intro
```

`intro:intro` 是对话引用，格式为 `脚本:对话`。脚本 ID 来自文件路径相对 `dialog/` 的部分：`data/village/dialog/intro.txt` 的脚本 ID 是 `intro`，命名空间不参与 ID；分界线之前的动作属于默认对话，默认对话的名称与脚本相同，所以引用写成 `intro:intro`。命令的输入过程中可以用 Tab 补全对话名。

对白开始播放。每条对白作为一条系统聊天消息发送给观众，等显示时长结束后发送下一行，之前的行留在聊天记录里：

- 基础显示时长为 20 游戏刻（1 秒），加上人物名称与 2（冒号与空格）以及全部字面文本的长度，最多 200 游戏刻（10 秒）；颜色代码与内联命令的源文本和输出都不计入，旁白行只累加正文；
- 两行对白之间默认间隔 1 游戏刻；
- 全部对白播完，对话自动结束。

对白默认只发给执行命令的玩家（`@s`）。要让其他玩家看到，在对白行末尾留一个空格再写观众选择器，例如 `Bob: 你好 @a`；`@a` 前没有空白时会被当作正文。也可以在自己的数据包里新建 `data/storyteller/settings.json`，写入 `defaultAudienceSelector`（例如设为 `@a`），覆盖模组内置的同名文件。设置文件在脚本加载时读取，修改后重新 `/reload`。

想重看一遍，先清掉当前进度：

```text
/st reset
```

再次执行 `goto` 即可。

## 出问题的时候

- **`/reload` 报错**：脚本文法错误会让整个数据包加载失败，旧脚本继续工作。重载开始时聊天栏先显示 `Reloading!`，失败后再显示 `Reload failed; keeping old data`，两条提示都不含错误位置。带行号的语法错误与异常信息写在 `logs/latest.log`，单人存档看客户端日志，专用服务器看服务端日志。打开日志按提示的行号修改后重新 `/reload`。
- **脚本没被识别**：检查文件位置。脚本必须放在 `data/<命名空间>/dialog/` 下，扩展名是 `.txt`。
- **`goto` 提示 `Unknown dialog script`**：脚本 ID 不存在，检查 `data/<命名空间>/dialog/` 下的文件路径是否与引用中的脚本 ID 一致。
- **`goto` 提示 `Unknown dialog`**：脚本存在但没有这个对话，检查分界线后的对话名称。
- **`goto` 提示 `Invalid dialog reference`**：引用格式不完整，或者省略脚本名时没有正在进行的对话。
- **`goto` 提示 `Dialog is not allowed by the current frame`**：当前对话的 `expect` 列表不允许跳转到目标。

下一章开始系统学习脚本的写法。
