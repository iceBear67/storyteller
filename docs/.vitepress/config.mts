import { defineConfig } from 'vitepress'
import mcfunctionGrammar from './syntaxes/mcfunction.tmLanguage.json' with { type: 'json' }
import storytellerDialogGrammar from './syntaxes/storyteller-dialog.tmLanguage.json' with { type: 'json' }

export default defineConfig({
  lang: 'zh-CN',
  title: 'Storyteller',
  description: '用数据包脚本驱动的 Minecraft RPG 对话与叙事系统',
  markdown: {
    languages: [
      'javascript',
      mcfunctionGrammar as any,
      storytellerDialogGrammar as any
    ]
  },
  themeConfig: {
    nav: [
      { text: '文档', link: '/tutorial/setup' }
    ],
    sidebar: [
      {
        text: '教程（Getting Started）',
        items: [
          { text: '准备工作与第一个工程', link: '/tutorial/setup' },
          { text: '编写对话剧本', link: '/tutorial/dialogue-basics' },
          { text: '深入状态系统', link: '/tutorial/state-and-quests' },
          { text: '触发器、选择器与脚本函数', link: '/tutorial/world-integration' },
          { text: 'NPC 与基础行为', link: '/tutorial/npc' },
          { text: '自定义物品与配方', link: '/tutorial/items' },
          { text: 'NPC 动画与技能演出', link: '/tutorial/npc-skills' },
          { text: '实战案例：旧灯塔的火种', link: '/tutorial/example-quest' },
          { text: '调试与排错', link: '/tutorial/debugging' }
        ]
      },
      {
        text: '进阶教程（Advanced）',
        items: [
          { text: 'MC Goal 系统与自定义 Goal', link: '/advanced/custom-goals' },
          { text: '用 SkillController 编写高级技能 Goal', link: '/advanced/skill-controller-goal' }
        ]
      },
      {
        text: '工具链（Toolchain）',
        items: [
          { text: '工作区结构', link: '/toolchain/workspace' },
          { text: 'stc 与配置', link: '/toolchain/stc' },
          { text: 'VS Code 扩展', link: '/toolchain/vscode' },
          { text: '工程最佳实践', link: '/toolchain/best-practices' }
        ]
      },
      {
        text: '参考（Reference）',
        items: [
          { text: '脚本文法', link: '/reference/syntax' },
          { text: '对话运行机制', link: '/reference/runtime' },
          { text: '命令与权限', link: '/reference/commands' },
          { text: '条件表达式与选择器', link: '/reference/conditions' },
          { text: '状态、存档与校验和', link: '/reference/state' },
          { text: '配置', link: '/reference/configuration' },
          { text: '脚本函数', link: '/reference/script-functions' },
          { text: '触发实体', link: '/reference/entities' },
          { text: 'NPC、行为与技能', link: '/reference/npc' },
          { text: '自定义物品', link: '/reference/items' }
        ]
      }
    ],
    outline: {
      level: [2, 3],
      label: '本页目录'
    },
    docFooter: {
      prev: '上一页',
      next: '下一页'
    },
    socialLinks: [
      { icon: 'github', link: 'https://github.com/iceBear67/storyteller' }
    ]
  }
})
