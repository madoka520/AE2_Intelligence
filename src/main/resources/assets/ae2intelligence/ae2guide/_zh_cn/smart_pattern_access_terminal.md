---
navigation:
  parent: ae2intelligence:index.md
  title: 智能样板管理终端
  icon: ae2intelligence:smart_pattern_access_terminal
  position: 20
item_ids:
- ae2intelligence:smart_pattern_access_terminal
- ae2intelligence:wireless_smart_pattern_access_terminal
---

# 智能样板管理终端

可安装在 ME 线缆任意一侧的部件。空手右键打开**样板总览**：网络中的每条样板是一个节点（图标 = 产物），按产物所属模组分框，框内绘制「产物 → 输入」连线。

<RecipeFor id="ae2intelligence:smart_pattern_access_terminal" />

## 交互

- **搜索**：标题栏的搜索框按产物名、输入材料名或物品 ID 过滤。
- **双击**节点：就地编辑该样板——打开 AE2 原版编码界面（输出槽显示原样板，样板槽锁定）；编码写回供应器原槽位、不消耗空白样板，完成后自动返回总览。
- **右键**节点：将该样板从供应器取出入背包；总览立即刷新。
- **样板缓存**：右上角按钮远程打开网络上的 <ItemLink id="ae2intelligence:pattern_cache" />；网络上没有缓存器时按钮会标示。

## 终端融合

将本终端与 AE2 原版样板访问终端（或其它模组的同类终端）在合成格里合成即可**融合**：产物仍是智能终端，并可在标题栏切换到对方的界面；融合清单存储在物品上。

## 无线版

<RecipeFor id="ae2intelligence:wireless_smart_pattern_access_terminal" />

无线版需要 AE2 Wireless Terminal Library。它远程打开样板总览，并可装入无线通用终端（WUT）。
独立工作：网络里不需要放置有线终端。
