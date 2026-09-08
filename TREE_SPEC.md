# 智能合成树规范（TREE SPEC）

> **文档地位**：本文件是合成树的单一权威规范。实现与规范冲突时，以本规范为准；
> 改行为必须先改这里。AGENTS.md 是开发记忆（导航/坑），规则本体引用本规范。
> 规则编号 S-n，引用格式 `SPEC S-n`。MUST = 强制，NEVER = 禁止。

## 1. 总览

- 合成树 = 目标物品的全部配方分支的递归展开：物品节点 → 配方/机器行 → 材料（物品/流体/化学品）→ 递归。
- **服务端权威**：树的解析、记忆、过滤全部在服务端；客户端是纯视图（收树数据渲染、发意图载荷）。
- 纯客户端的视图状态只有三样：视口（缩放/平移）、"收"按钮的显示深度、机器行悬浮展开——它们不发包、不持久化（S-30、S-31）。

## 2. 节点模型

### 2.1 节点内容形态（绘制与命中的分派序，`TreeGraph.contentOf`）

| 序 | 形态 | 判定 | 渲染 |
|---|---|---|---|
| 1 | 机器行（OPTIONS） | machines 非空 | 行内选项图标，默认只画选中/首个，悬浮展开全部 |
| 2 | 材料（CUSTOM） | material 非空 | 键空间描述符自绘（MaterialKinds） |
| 3 | 文字回退（TEXT） | label 非空且 stack 为空 | 文字标签（图标缺失的模组） |
| 4 | 物品（ITEM） | 其余 | 物品图标 |

tooltip 标题分派（`NodeTooltip.appendTitle`）MUST 与此同序（SPEC S-10）。

### 2.2 层级奇偶不变量（S-11）

物品/材料产物恒在偶数深度，机器行恒在奇数深度。"收"按钮的折叠上限恒落奇数层
（机器行连同其下材料一起收进父物品，不产生"只留机器行"的中间态）。

### 2.3 身份键（key，S-12）

- 物品节点 = 物品注册 id（如 `minecraft:iron_ingot`）。
- 材料节点 = 自描述材料键 `"键空间:id"`（如 `chem:mekanism:hydrogen`，至少两个冒号）。
- **MUST**：截断/选择/解锁/拉黑/双击身份统一消费 `SmartNodeData.key`（组装时算好），
  NEVER 在事件代码里重推。物品/材料通道路由凭键形态（`MaterialSpec.isMaterialKey`），
  NEVER 注册表嗅探。

### 2.4 节点种类（NodeKind，状态色单一权威）

判定优先级：截断 > 黑名单 > 样板覆盖 > 环 > 机器行 > 锁定 > hub > 配方/原料。
色板见 §7；判定与取色 MUST 只经 `NodeKind`，NEVER 两处各算。

## 3. 树协议（S2C `TreeData`）

### 3.1 行格式（15 列，分号分隔）

```
depth;item;branchRecipe;recipeId;truncated;cycle;inputsSummary;blacklisted;
amount;processing;patternCovered;patternCollapsed;label;machines;material
```

- 空值统一 `-`；label 内 `;`→`,`、换行→空格。
- machines = 逗号列表，每条 `"配方id@类型uid@兜底图标id"`。
- material = `"键空间:id 数量"`（`MaterialSpec.format()`）。
- 加列只改 `TreeData`（两端共用），旧列 NEVER 重排。

### 3.2 头行

| 行 | 语义 |
|---|---|
| `#bl;itemId` | 物品黑名单（弹窗管理用） |
| `#sel;key;recipeId;machine` | 生效配方选择（物品/材料同格式）；machine `-` = 未选 |
| `#mbl;machineKey` | 机器黑名单（客户端过滤查看器工作台位用） |

### 3.3 传输

树字符串单块 >32767 字符会踢连接 → MUST 按 30000 分块发送、客户端组装（S-32）。

### 3.4 协议版本演进

| 版本 | 变更 |
|---|---|
| v4 | #sel 第 4 列机器选择 |
| v6 | OpenPatternEditor 加 materialSpec |
| v7 | ToggleTruncation 去 boolean（自描述键）；材料配方定义加 kind 列 |
| v8 | 新增 C2S ToggleMachineBlacklist + #mbl 头行 |

## 4. C2S 载荷语义

所有载荷携带部件 `(pos, side)` 定位；服务端处理后重发整棵树。

| 载荷 | 键语义 | 服务端行为 |
|---|---|---|
| SetTarget | 物品 id | 换目标（记忆不清） |
| ToggleTruncation | 物品 id 或材料键 | 记忆 toggle 截断 |
| ToggleBlacklist | 物品 id | 部件黑名单 toggle；入单清截断（黑名单优先） |
| **ToggleMachineBlacklist** | 机器键（配方 id 或工作台位物品 id） | 记忆 toggle 机器黑名单（S-20） |
| SelectRecipe | 父键（物品/材料）+ 配方 id + 机器键 | 写选择+机器记忆；空串=清除；换配方清机器 |
| OpenPatternEditor | itemId/recipeId/materialSpec | 打开处理样板编辑（材料路径 itemId 置空） |
| TogglePatternExpand | 物品 id | 样板折叠的手动展开 toggle |
| ExternalRecipes | ExternalRecipeDef 列表 | 稳定键去重合并；新增才重发 |
| ChemicalRecipes | MaterialRecipeDef 列表（带 kind） | 键空间→材料键两级分组合并；新增才重发 |

## 5. 状态权威与记忆

- **SmartTreeMemory（世界级存档）是唯一权威**（S-33）：配方选择、机器选择、截断
  （物品+材料）、样板展开、机器黑名单。部件 NBT 字段只是处理器同步写入的旧数据镜像，
  NEVER 参与解析决策；NEVER 恢复"播种"（把部件旧数据写回记忆）。
- 机器黑名单存记忆（`machine_blacklist`，字符串键集合），跨终端/跨会话共享（S-20）。

## 6. 交互规范

### 6.1 手势矩阵（MUST 全表一致；tooltip 提示与资格判定共用 `NodeGestures`，NEVER 漂移）

| 节点＼手势 | 左键 | 右键 | 中键 / Shift+左键 | 双击 |
|---|---|---|---|---|
| 物品节点 | 分支选用/解锁（双击资格节点挂起到窗口结束） | 截断；样板覆盖=展开/收起 | 拉黑物品 | 进样板编辑 |
| 机器行（框） | 点中图标=选用该机器；框上无动作 | 无 | 无 | 无（化学品配方行除外） |
| 机器图标 | 为父选用该机器 | 无 | **拉黑该机器（S-20）** | 无 |
| 材料叶子 | 已选分支：解锁 | 截断（同物品语义） | 无 | 带配方时可编辑 |

### 6.2 双击窗口（S-34）

- 窗口 400ms；同身份连点 = 双击；有双击资格的节点其未修饰左键挂起到窗口结束，
  双击发生即取消（防第一下误触发）。
- 行内选项（机器图标）与 Shift+左键 NEVER 挂起（立即执行）。
- 化学品配方机器行的双击身份 = key+"#"+recipeId（图标物品相同，不拼会误判同节点）。

### 6.3 机器行展开（S-35）

默认只显示选中/首个机器；悬浮整行展开全部：真实布局推让（邻居推开）+ 指数缓动 +
500ms 离开宽限；NEVER 用浮层遮挡。点选机器立即执行、不等双击窗口。

### 6.4 视口（S-30）

拖拽零钳制（可拖出画面）；滚轮缩放 0.5~2.5 倍（视口中心锚点）；换目标（根物品变化）
重置+整树纵向适配；同树更新携带旧视口。

### 6.5 "收"按钮（S-31）

纯客户端视图折叠（奇偶层见 §2.2），不发包不持久化，新树数据到达即复位。
NEVER 恢复服务端 viewDepth 截断方案（历史死案）。

## 7. 视觉规范

NodeKind 色板（UiStyle 单一权威）：截断=金 `TRUNCATED`、黑名单=深红、样板=绿、
环=蓝、机器行=蓝灰 `MACHINE`、锁定=主题紫 `FLUIX`、hub=黄、配方=青、原料=灰。
状态色 = 半透明底 + 描边；数量角标 <=1 不显示；连线 2px，单子节点直线、多子肘形。

## 8. 收割规范

- 未解析判定 MUST 覆盖三形态（S-40）：1) 无配方无子行的原料叶子；2) 方法行材料摘要为空；
  3) 仅以合成配方解析的物品（机器配方被 hasReal 丢弃又被合成遮蔽）。
- hasReal 三类材料一起判（物品/流体/化学品任一非空即真）。
- 合并去重 MUST 用稳定键（含 ItemStack 的 record NEVER 用 equals 去重）；
  收割轮次上限 3；查看器工作台位并查本行全部类别。

## 9. 扩展规范（新增材料键空间，三步契约，S-50）

1. `MaterialSpec.KINDS` 登记 + `toGenericStack()` 编码分支；
2. 客户端 `MaterialKinds` 注册描述符（标题/绘制/tooltip/harvestUpstream）；
3. 有生产配方源则实现收割侧上报（MaterialRecipeDef 带 kind）。
事件路由/手势资格/布局/协议 handler/记忆 NEVER 因新增类型改动。

## 10. 不变量清单（速查）

| # | 不变量 |
|---|---|
| S-10 | tooltip 分派序与 contentOf 一致 |
| S-11 | 物品偶数层/机器行奇数层 |
| S-12 | 身份键统一 key；材料键自描述形态 |
| S-20 | 机器黑名单：过滤层 = 服务端候选（eligibleCandidates + 化学品机器行）+ 客户端工作台位追加；移除走黑名单弹窗 toggle；拉黑 NEVER 清除选择记忆（选择回退配方级高亮） |
| S-30 | 视口三行为（§6.4） |
| S-31 | "收"纯客户端 |
| S-32 | 树数据 30000 分块 |
| S-33 | 记忆唯一权威；禁播种 |
| S-34 | 双击窗口语义（§6.2） |
| S-35 | 机器行展开（§6.3） |
| S-40 | 收割三形态 + 稳定键 |
| S-50 | 新增类型三步契约 |

历史否决案（NEVER 复活）：服务端 viewDepth 截断；播种机制；水桶化/展开水桶获取链；
`jei/`、`chem/` 协议前缀改名。
