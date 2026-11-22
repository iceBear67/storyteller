---
layout: home

hero:
  name: Storyteller
  text: 写剧本，而不是拼命令方块
  tagline: 让每一位 Minecraft 地图作者都能轻松做出有剧情、有选择、有演出的 RPG 地图
  actions:
    - theme: brand
      text: 从零开始
      link: /tutorial/setup
    - theme: alt
      text: 看完整案例学起
      link: /tutorial/example-quest
    - theme: alt
      text: 查阅参考手册
      link: /reference/syntax

features:
  - title: 像写剧本一样写对话
    details: 用最直白的文本写下角色台词、旁白和分支选项，装好 VS Code 扩展后自动获得高亮、查错与一键同步到游戏存档。
  - title: 记住玩家的每一次选择
    details: 玩家的任务进度、好感度和收集到的线索会自动存进世界存档；修改台词重载数据包也不会弄丢玩家进度。
  - title: 把剧情融进地图的每个角落
    details: 放置隐形触发器就能在玩家进门、点机关或敲方块时自动触发剧情，还能和原版命令方块无缝配合。
  - title: 会转头说话的 NPC 与专属道具
    details: 轻松定制 NPC 的外观、语音、走动行为和炫酷动作动画，还能做出右键就能触发剧情的专属物品与合成配方。
---

## 怎么阅读这份文档？

文档分为四部分，都在左侧目录里：

- **教程（Getting Started）**：面向 Minecraft 地图作者编写，不需要编程基础。从装好环境开始，一步步带你学会写对话、管状态、放触发器、做 NPC 与专属道具，并通过完整案例[《旧灯塔的火种》](/tutorial/example-quest)串起完整创作流程。
- **进阶教程（Advanced）**：针对特定机制的深度专题（如 [MC Goal 系统与自定义 Goal](/advanced/custom-goals)、[用 `SkillController` 编写高级技能 Goal](/advanced/skill-controller-goal)），适合希望结合脚本与原版底层系统做高自由度玩法的作者。
- **工具链（Toolchain）**：覆盖[工作区结构](/toolchain/workspace)、[`stc` 与配置](/toolchain/stc)、[VS Code 扩展](/toolchain/vscode)与[工程最佳实践](/toolchain/best-practices)。
- **参考（Reference）**：事无巨细的工具书，完整列出全部语法、配置字段、命令权限、边界规则与源码位置，遇到细节问题随时来查。
