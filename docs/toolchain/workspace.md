# 工作区结构

Storyteller 工具链（`stc` 与 VS Code 扩展）将资源包和数据包统一放在同一个工作区目录里管理，通过构建管线自动完成拆分打包、动画同步与自定义物品改写。

## 标准目录布局

```text
my-rpg/
├── pack.json                         # 必填：同时描述资源包与数据包元数据
├── stc.json                          # 可选：团队共享的工作区配置（建议纳入 Git）
├── .stc/
│   └── overrides.json                # 可选：本机覆盖配置（切勿纳入 Git）
├── build/                            # 默认构建产物目录（切勿纳入 Git）
│   ├── assets.zip
│   └── data.zip
├── assets/                           # 资源包源目录（可通过 pack.assetsDirectory 修改）
│   └── myrpg/
│       ├── items/                    # 自定义物品客户端模型（对应 item.model）
│       ├── textures/                 # 贴图
│       └── geckolib/models/          # GeckoLib 几何模型（.geo.json）
└── data/                             # 数据包源目录（可通过 pack.dataDirectory 修改）
    ├── storyteller/
    │   └── settings.json             # Storyteller 全局设置（默认观众与 load 脚本）
    └── myrpg/                        # 你的地图命名空间
        ├── dialog/                   # 对话脚本（.txt）
        ├── npc/                      # NPC 定义（.json）
        ├── item/                     # 自定义物品定义（.json）
        ├── animation/                # GeckoLib 动画（.json，构建时自动复制到资源包）
        ├── skill/                    # 纯动画技能定义（.json）
        ├── scripts/                  # JS 脚本函数与配置脚本（.mjs）
        ├── recipe/                   # 合成配方（支持 #<自定义物品ID> 改写）
        └── loot_table/               # 战利品表（支持 #<自定义物品ID> 改写）
```

## 工作区专用 `pack.json`

`stc` 工作区根目录使用 `pack.json` 作为清单文件，其中 `pack.description`、`pack.resourcepack` 与 `pack.datapack` 为必填字段，且后两者必须是非空对象：

```json
{
  "pack": {
    "description": "My RPG Map",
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

此外支持 Minecraft `pack.mcmeta` 规范中除 `pack` 外的全部顶层可选对象字段（`features`、`filter`、`overlays`、`language`）。构建时，`stc build` 会自动将 `pack.json` 拆分成两份标准的 Minecraft `pack.mcmeta`：
- 输出到资源包的 `pack.mcmeta`：合并 `description` 与 `resourcepack` 写入 `pack`，并选择性复制 `language`、`filter`、`overlays`；
- 输出到数据包的 `pack.mcmeta`：合并 `description` 与 `datapack` 写入 `pack`，并选择性复制 `features`、`filter`、`overlays`。

缺少 `pack` 必填字段、`resourcepack`/`datapack` 为空对象，或可选顶层字段非 JSON 对象时，`stc lint`、`stc build` 以及按工作区执行的 `stc fmt` 均会报错。

## 源文件与构建产物映射

`stc build` 在写出产物前，会对源目录做两项自动转换（源文件本身保持不变）：

1. **动画单源同步**：
   读取数据包中的 `data/<命名空间>/animation/**/*.json`，把各片段 `timeline` 中的字符串数组事件按换行拼接后，写入资源包的 `assets/<命名空间>/geckolib/animations/` 对应路径，同时原样保留数据包中的动画文件。
   - 若资源包源目录中已经存在同名动画文件，构建直接失败以防冲突。
2. **自定义物品改写（`itemrewrite`）**：
   读取 `data/<命名空间>/item/**/*.json`，将 `recipe/` 与 `loot_table/` 中的 `#<定义ID>` 展开为底层物品、组件补丁与 `fabric:custom_data` 匹配规则。未被改写的文件按原始字节复制。

## 构建输出模式与目录部署规则

`stc build` 支持两种输出形式：

| 模式 | 触发方式 | 输出位置 |
| --- | --- | --- |
| 压缩包模式（默认） | `stc build` | `<工作区>/build/assets.zip` 与 `<工作区>/build/data.zip` |
| 世界目录部署模式 | `stc build --world <存档目录>` 或配置 `build.watch.outputWorldDir` 后执行 `--watch` | `<存档>/datapacks/<工作区目录名>/` 与 `<MC根目录>/resourcepacks/<工作区目录名>/` |

关于世界目录部署的约束：
- `<存档目录>` 必须已存在，且其父目录名称必须为 `saves`（工具据此反推 `<Minecraft 根目录>`）。
- 部署时仅会先删除目标目录中的旧 `pack.mcmeta` 以及对应的 `assets/` 或 `data/` 子目录再写入新文件，目标目录中其他文件会被保留。

## 自定义源目录

可以通过 `stc.json` 中的 `pack.assetsDirectory` 和 `pack.dataDirectory` 自定义资源包与数据包源目录名称，但需满足：
- 不能等于工作区根目录，也不能位于 `build/` 之下；
- 若把 `pack.dataDirectory` 改为非 `data` 名称，需在 VS Code 中手动将脚本文件关联到 `storyteller-dialog` 语言。
