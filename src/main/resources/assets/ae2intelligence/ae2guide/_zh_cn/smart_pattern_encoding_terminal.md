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

可安装在 ME 线缆任意一侧的部件。空手右键打开**合成树**：选定目标物品后，它的全部制作方式（原版配方 + 从 EMI/JEI 收集的机器配方）展开成树——产物在上、材料在下，机器行按材料组分组并列出全部可用机器。

<RecipeFor id="ae2intelligence:smart_pattern_encoding_terminal" />

## 交互

- **左键**分支：为多配方物品选用其中一条配方；再点机器图标选定机器。
- **右键**节点：截断或恢复该分支——配方控制的核心：先看全貌，再决定展开什么。
- **双击**节点：当场为该产物编码一条样板（处理样板支持流体与化学品输入）。
- **批量编码**：搜索行末的样板图标为树上所有尚无样板的物品生成样板。样板一律投放贴机器的供应器——合成样板进贴分子装配室的供应器，处理样板进贴对应机器的供应器；放不下的进入 <ItemLink id="ae2intelligence:pattern_cache" />。任一多配方物品未选定分支时，整批拒绝并列出待选择的物品。
- **切换终端**：标题栏可切换到 AE2 原版样板编码终端（手动制作自定义样板）；其中的返回按钮回到合成树。

## 备注

- 配方选择、机器选择、截断与黑名单在同一网络的所有终端间共享。
- 兼容 EMI 或 JEI；安装 Applied Mekanistics 后，化学品可直接进入样板输入。

## 无线版

<RecipeFor id="ae2intelligence:wireless_smart_pattern_encoding_terminal" />

无线版需要 AE2 Wireless Terminal Library。它链接 ME 网络远程打开合成树，并可装入无线通用终端（WUT）。
独立工作：网络里不需要放置有线终端。合成树目标与物品黑名单保存在终端物品上。
