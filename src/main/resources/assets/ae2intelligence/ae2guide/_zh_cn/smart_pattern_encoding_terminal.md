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

可安装在 ME 线缆任一侧的部件。空手右键打开**合成树**：选定目标物品后，其全部制作方式（原版配方，以及从 EMI 或 JEI 收集的机器配方）以树的形式展开——产物在上、材料在下；机器行按材料分组，并列出该配方可用的全部机器。

<RecipeFor id="ae2intelligence:smart_pattern_encoding_terminal" />

## 交互

- **左键点击**分支：为多配方物品选用其中一条配方；随后点击机器图标可指定该配方使用的机器。
- **右键点击**节点：截断或恢复该分支，用于控制树的展开范围。
- **双击**节点：为该产物编码一条样板；处理样板支持流体与化学品输入。
- **批量编码**：搜索行末的样板图标为树上所有尚无样板的物品生成样板。样板投放至对应机器旁的供应器——合成样板投放至分子装配室旁的供应器，处理样板投放至对应机器旁的供应器；无法投放的样板进入 <ItemLink id="ae2intelligence:pattern_cache" />。若存在未选定分支的多配方物品，整批操作被拒绝，并列出待选择的物品。
- **切换终端**：标题栏的切换按钮打开 AE2 原版样板编码终端，用于手工制作自定义样板；原版界面中的返回按钮回到合成树。

## 说明

- 配方选择、机器选择、截断与黑名单在同一网络的所有终端之间共享。
- 机器配方需要 EMI 或 JEI 之一提供；安装 Applied Mekanistics 后，化学品可直接作为样板输入。

## 无线版

无线版需要 AE2 Wireless Terminal Library。它链接 ME 网络并远程打开合成树，可安装到无线通用终端中。无线版不依赖网络中的有线终端；合成树目标与物品黑名单保存在终端物品自身。

<Row>
  <Recipe id="ae2intelligence:wireless_smart_pattern_encoding_terminal" fallbackText="" />
  <Recipe id="ae2intelligence:upgrade_wireless_smart_pattern_encoding_terminal" fallbackText="" />
</Row>
