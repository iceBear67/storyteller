# 条件表达式与选择器

## 条件表达式（GraalJS）

条件表达式用于三个位置：

- 动作行前导条件 `(expr)`：必须返回 `boolean`，否则报错。
- 流程守卫命令 `check expr`：以 `Boolean(expr)` 按 JS 真值规则求值。
- 原版实体选择器 `st_predicate=expr`：必须返回 `boolean`，否则报错。

> 注：NPC 技能状态机的 `when` 表达式运行在独立的求值环境中，详见[NPC、行为与技能](/reference/npc)。

### 执行环境与沙箱限制

- 相同源码的表达式只编译一次并复用。
- **可用内置对象**：`Math`、`JSON`、`Number`、`String`、`Boolean`、`Array`、`Object`、`Date`、`RegExp`、`parseInt`、`parseFloat`、`isNaN`、`isFinite`、`NaN`、`Infinity`、`undefined`。
- **不可用对象**：`globalThis`、`console`、`Map`、`Set` 等未暴露；所有变量绑定均为只读，尝试赋值会报错或无效。

### 变量查找优先级

求值时按以下顺序解析标识符：

1. **6 个活动对话 Frame 派生变量**：
   - `currentScriptId`
   - `currentDialogId`
   - `actionIndex`
   - `actionTicks`（动作开始前为 `null`，此时会回退查找状态中的同名键）
   - `sessionIntervalTicks`
   - `sessionNextActionTick`
   - 无活动对话时以上变量均为 `undefined`；请避免将普通状态命名为这 6 个名称。
2. **玩家状态**：仅合法 JavaScript 标识符可直接按名称引用；`dialogStack`、`dialogScriptChecksum`、`dialogSuspended` 不可见。
3. **全局状态**：与玩家状态同名时玩家状态优先；也可通过 `global.key` 或 `global["非标识符键"]` 显式访问全局状态。
4. **未定义回退**：均不存在时返回 `undefined`（推荐用 `key == null` 判断未设置）。

### 类型映射

| 存档类型 | JS 中的类型 |
| --- | --- |
| `Boolean` | `boolean` |
| `Byte` / `Short` / `Int` / `Long` / `Float` / `Double` | `number` |
| `String` | `string` |
| `List` | `Array` |
| `Map<String, Any>` | `Object` |

### 异常处理

三种调用位置的异常均会记录服务端日志，并在全局调试模式开启时广播给全部在线玩家，但对会话的影响不同：

| 位置 | 异常后果 |
| --- | --- |
| 动作行 `(expr)` | 挂起玩家对话（`dialogSuspended = true`） |
| `check expr` | 终止当前命令序列剩余命令，继续下一动作（**不挂起**） |
| `st_predicate=expr` | 该候选玩家视为不匹配 |

---

## 原版实体选择器字段

`StateSelectorOptions` 向原版实体选择器注册了三个字段。这三个字段**仅匹配玩家**，且在同一选择器中每个字段最多出现一次：

| 字段 | 语法 | 规则与边界 |
| --- | --- | --- |
| `st_key` | `st_key=<键名>` | 匹配存在该状态键的玩家（查玩家状态与全局状态）；拒绝 3 个内部保留键；**读不到 6 个 Frame 派生变量**。 |
| `st_value` | `st_value=<值>` | 将 `st_key` 对应状态值转为字符串后与给定字面量精确比对。**必须写在同选择器的 `st_key` 之后**。不加引号时仅允许 `[A-Za-z0-9_.-+]`；含空格、逗号、冒号、斜杠、`!`、`=` 等字符时需加引号。 |
| `st_predicate` | `st_predicate=<表达式>` | 对每个候选玩家求值条件表达式（可访问 6 个 Frame 派生变量与 `global`）。含特殊字符时需加引号。 |

### 示例

```mcfunction
# 选中所有已完成灯塔任务的玩家
@a[st_key=quest_lighthouse,st_value=3]

# 选中金币大于等于 50 且尚未获得 VIP 标记的玩家
@a[st_predicate="coins >= 50 && !vip"]

# 选中正处于特定脚本对话中的玩家
@a[st_predicate="currentScriptId === 'keeper'"]
```
