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

放置在 ME 网络上的方块，以自身库存存放暂未部署的已编码样板。

<RecipeFor id="ae2intelligence:pattern_cache" />

## 工作方式

- **批量编码的备用存放位置**：生成的样板无法投放时（网络中不存在对应机器旁的供应器，或其槽位已满），该样板存入网络上的样板缓存器；后续批量编码会自动取用并部署已缓存的样板，不重复消耗空白样板。
- **直接存取**：右键打开缓存视图，初始 54 格，填满后自动扩页；仅接受已编码的样板，空白样板与普通物品无法放入。
- **内容随方块保留**：缓存内容即方块自身的库存；拆下方块时，全部样板保存在掉落物中，重新放置后原样恢复。

## 部署

放置在线缆旁以接入网络。网络中存在多台缓存器时，批量编码按坐标顺序投放；
<ItemLink id="ae2intelligence:smart_pattern_access_terminal" /> 的「样板缓存」按钮可远程打开缓存器。

> 网络中不存在缓存器时，批量编码整体被拒绝；终端的缓存按钮会标示该状态。
