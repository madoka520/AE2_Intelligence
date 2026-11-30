---
item_ids:
  - ae2intelligence:pattern_cache
navigation:
  parent: ae2intelligence:index.md
  title: 样板缓存器
  icon: ae2intelligence:pattern_cache
  position: 40
---

# 样板缓存器

一台放在 ME 网络上的方块，其自身库存存放暂时没在用的已编码样板。

<RecipeFor id="ae2intelligence:pattern_cache" />

## 工作方式

- **批量编码的兜底去处**：生成的样板无处投放时（没有对应机器的供应器、或其槽位已满），样板存进网络上的样板缓存器；后续批量生成自动取用并部署，不重复消耗空白样板。
- **直接存取**：右键打开 54 格起步的滚动视图，满了自动扩页；只收已编码的样板，空白样板与普通物品放不进去。
- **内容随方块走**：缓存内容即方块自身的库存——拆下方块，全部样板保留在掉落物中，再次放置即原样恢复。

## 部署

放在线缆旁接入网络。网络上有多台缓存器时，批量编码按坐标顺序投放；
<ItemLink id="ae2intelligence:smart_pattern_access_terminal" /> 的「样板缓存」按钮可远程代开。

> 网络上没有任何缓存器时，批量编码整体拒绝；终端的缓存按钮会标示这一状态。
