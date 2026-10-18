---
navigation:
  parent: ae2intelligence:index.md
  title: 智能样板编码终端
  icon: ae2intelligence:smart_pattern_encoding_terminal
  position: 10
item_ids:
- ae2intelligence:smart_pattern_encoding_terminal
- ae2intelligence:wireless_smart_pattern_encoding_terminal
---

# 智能样板编码终端

<RecipeFor id="ae2intelligence:smart_pattern_encoding_terminal" />

可安装在ME线缆任意一侧的部件。空手右键打开**合成树**界面：选定一个目标物品后，它的全部制作路线
（原版配方 + EMI/JEI 收割的机器配方）会展开成一棵树——产物在上、材料在下，机器行按材料分组
并列出全部可用工作台。

## 在树上做什么

- **左键**分支：多配方物品选定用哪条路线；再次点击机器图标选定用哪台机器。
- **右键**节点：截断/恢复该分支（配方可控性的核心——先看全貌再决定展开哪条）。
- **双击**节点：直接为该产物编码样板（处理样板支持流体/化学品输入）。
- **批量编码**：搜索行末尾的处理样板图标，为树上**所有还没有样板的物品**一次性生成样板；
  样板一律贴到对应机器的供应器（合成样板进贴分子装配室的供应器，处理样板进贴对应机器
  的供应器），放不下时进样板缓存器。多配方物品未选定分支时会拒绝
  整个批量并列名提示——不猜，宁可让你先选。
- **切换终端**：标题行可切换到 AE2 原版样板编码终端界面（手动编码自定义样板），界面内
  的返回按钮可回到合成树。

## 其它

- 配方选择/机器选择/截断/黑名单全部**跨终端共享记忆**（同一网络）。
- EMI 与 JEI 二选一皆可；配合 Applied Mekanistics 时化学品可直接进入样板输入。
<RecipeFor id="ae2intelligence:wireless_smart_pattern_encoding_terminal" />

- **无线智能样板编码终端**：需安装 AE2 无线终端库，可链接 ME 网络远程打开合成树，
  也可作为无线通用终端（WUT）的一个终端被循环切换。
