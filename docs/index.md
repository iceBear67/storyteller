---
layout: home

hero:
  name: Storyteller
  text: 用数据包脚本驱动对话
  tagline: 为 Minecraft RPG 地图准备的对话系统
  actions:
    - theme: brand
      text: 快速开始
      link: /tutorial/setup
    - theme: alt
      text: 脚本文法
      link: /reference/syntax

features:
  - title: 脚本驱动
    details: 对话写在 data/<命名空间>/dialog/ 下的文本文件里，修改后重载数据包即可生效。
  - title: 条件与选择
    details: 每个动作都可以附带条件，点击对白做出选择，玩家的选择写进状态，改变后续剧情。
  - title: 脚本函数
    details: 在 data/<命名空间>/scripts/ 下用 ES 模块导出函数，通过 /st run 运行，可以读写玩家状态与全局状态。
  - title: 进度存档
    details: 玩家的对话进度保存在世界存档里；脚本内容不变时，下线重进从上次的位置继续。改变对话 ID、动作、条件、文本或命令会让进度从头开始，修改注释与空行不受影响。
  - title: 地图集成
    details: 三种触发实体把区域、交互与方块事件接进对话，实体选择器把状态带进任意原版命令。
  - title: NPC 与技能
    details: 用 data/<命名空间>/npc/ 定义角色的外观、物品栏与行为，用技能与动画文件播放动作；对白出现同名角色时，角色会转向玩家并播放声音。
  - title: 自定义物品
    details: 数据包声明物品的模型、名称与 component，通过 /st give 发放；客户端需要安装模组与依赖，资源包提供物品模型。
  - title: 调试工具
    details: /st debug 打开调试信息与触发实体线框，/st debug dump、trace 与 suspend 查看状态并恢复挂起的对话。
---

## 这是什么

Storyteller 是一个 Fabric 模组，用来在地图里编排对话。它从数据包读取脚本，按游戏刻依次显示对白、执行命令，并把玩家进度写入世界存档。
