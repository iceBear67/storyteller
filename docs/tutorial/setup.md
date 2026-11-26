# 准备工作与第一个工程

这一章带你装好模组与编辑器，搭起第一个 Storyteller 工程并跑通「编辑 → 自动同步 → `/reload` → 播放对话」的开发流程。

## 安装模组

Storyteller 运行在 **Minecraft 26.3（Fabric）** 上。单人世界以及联机的客户端、服务端 `mods/` 目录都需要安装以下 4 个模组：

1. **Storyteller**
2. **Fabric API**
3. **Fabric Language Kotlin**
4. **GeckoLib**（`>= 5.5.7`，用于 NPC 模型与技能动画）

## 安装 VS Code 与扩展

Storyteller 推荐搭配 **[VS Code](https://code.visualstudio.com/)** 使用：

1. 安装 VS Code；
2. 在扩展商店搜索并安装 **Storyteller** 扩展。

无需手动下载命令行工具——**当扩展发现缺少配套的 `stc` 构建工具时，会自动帮你下载与管理**。打开对话脚本即可获得语法高亮、实时查错、跳转与自动同步功能。

::: details 进阶说明：手动指定或更新 `stc`
如需使用自己安装的 `stc`，可在 VS Code 设置中填写 `storyteller.stcPath`（留空时扩展会先查找系统 `PATH`，找不到再自动从 GitHub Releases 下载并校验 SHA-256）。离线环境可将 `storyteller.autoDownloadStc` 设为 `false`，随时通过命令面板的 `Storyteller: Download / Update stc Toolchain` 手动更新。习惯命令行的作者也可以直接在终端运行 `stc lint`、`stc build --watch` 或 `stc fmt`，详见[stc 与配置](/toolchain/stc)。
:::

## 创建工程目录

Storyteller 工程把资源包（`assets/`）和数据包（`data/`）统一放在同一个工作区目录中，同步时工具链会自动拆分部署到游戏的 `resourcepacks/` 与 `datapacks/`，并顺带处理动画同步和自定义物品配方改写。

新建一个空文件夹（例如 `my-rpg/`），先创建 2 个文件就能跑通第一段对话：

```text
my-rpg/
├── pack.json
└── data/
    └── myrpg/                        # 你的地图命名空间
        └── dialog/
            └── hello.txt             # 第一段对话脚本
```

::: details 完整工程目录预览（后续章节会陆续用到）
```text
my-rpg/
├── pack.json
├── assets/myrpg/
│   ├── items/                        # 自定义物品模型
│   ├── textures/                     # 贴图
│   └── geckolib/models/              # GeckoLib 3D 模型
└── data/
    ├── storyteller/
    │   └── settings.json             # Storyteller 全局数据包设置（可选）
    └── myrpg/
        ├── dialog/                   # 对话脚本（.txt）
        ├── npc/                      # NPC 定义（.json）
        ├── item/                     # 自定义物品（.json）
        ├── animation/                # GeckoLib 动画（.json，构建时自动同步到资源包）
        ├── skill/                    # NPC 技能（.json）
        └── scripts/                  # JS 脚本函数（.mjs）
```
:::

### 1. 编写 `pack.json`

Storyteller 工作区的 `pack.json` 同时声明了 `resourcepack` 与 `datapack` 的版本范围，打包时会自动拆分为资源包与数据包各自的 `pack.mcmeta`：

```json
{
  "pack": {
    "description": "我的第一张 Storyteller RPG 地图",
    "resourcepack": {
      "min_format": [97, 1],
      "max_format": [97, 1]
    },
    "datapack": {
      "min_format": [121, 0],
      "max_format": [121, 0]
    }
  }
}
```

### 2. 编写第一段对话：`data/myrpg/dialog/hello.txt`

```dialog
# 以 # 开头的行是注释，不会在游戏中显示
向导: 欢迎来到这片大陆，旅人！
向导: 刚上路肯定饿了吧，这块面包你先拿着。
[give @s minecraft:bread 1; playsound minecraft:entity.item.pickup master @s]
&6你收下了向导递来的面包。
```

::: details 进阶说明：脚本 ID 是怎么决定的？
游戏按「`dialog/` 下的相对路径去掉 `.txt`」识别脚本，例如 `data/myrpg/dialog/chapter1/intro.txt` 的脚本 ID 为 `chapter1/intro`。

注意**命名空间不参与脚本 ID**——若多个数据包里同时出现 `dialog/hello.txt`，加载时会因重名冲突失败。地图变大后建议按区域或章节建子目录（如 `dialog/town/blacksmith.txt`）。
:::

## 连接测试存档并运行

1. 进入测试存档，执行 `/st debug` 开启调试模式。
2. 用 VS Code 打开 `my-rpg/`，按 `Ctrl+Shift+P`（macOS 为 `Cmd+Shift+P`），运行 **`Storyteller: Select Minecraft World`**，选择当前打开的测试存档。
3. 再次打开命令面板，运行 **`Tasks: Run Task`** → **`storyteller.watch`** 启动自动同步。

::: tip 找不到测试存档的广播？
`Storyteller: Select Minecraft World` 通过本机回环网络自动发现正在运行且开启调试的测试存档。如果列表为空，请检查：
1. 游戏内是否已经执行了 `/st debug`；
2. 打开游戏目录下的 `config/storyteller.json`，确认 `announceWorld` 已设为 `true`（若为 `false`，改为 `true` 并**重启游戏**）：
   ```json
   {
     "announceWorld": true
   }
   ```
:::

> **[截图占位]**：在 VS Code 中运行 `Storyteller: Select Minecraft World` 选中测试存档，并启动 `storyteller.watch` 自动同步。

以后每次保存文件，扩展都会自动把更新后的内容同步进你的测试存档。

4. 回到游戏，重载数据包并播放对话：
   ```mcfunction
   /reload
   /st goto hello:hello
   ```

聊天栏会依次显示向导的两句对白，随后把一块面包发到你背包里并播放拾取音效，最后弹出金色的无说话人旁白。

::: tip 如果 `/reload` 提示 `Reload failed; keeping old data`
数据包里任意一处语法或配置错误都会让重载回退到旧数据。先查看 VS Code 的「问题（Problems）」面板；若对话脚本无报错，再打开游戏目录 `logs/latest.log` 搜索 `storyteller` 定位出错文件和行号。
:::

现在你已经跑通了整个开发闭环。下一章我们从一个具体的酒馆小场景出发，一步步写出带分支选择、状态记忆和节奏控制的完整对话。
