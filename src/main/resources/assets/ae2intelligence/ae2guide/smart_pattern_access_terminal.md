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

<RecipeFor id="ae2intelligence:smart_pattern_access_terminal" />

可安装在ME线缆任意一侧的部件。空手右键打开**样板总览**：网络里的每条样板是一个节点
（图标 = 产物），按产物所属模组分框展示，同模组内"产物 → 输入"的关系用连线呈现。

## 在总览上做什么

- **搜索**：标题行中央的搜索框，按产物名/输入材料名/物品 ID 过滤。
- **双击**节点：就地编辑该样板——打开 AE2 原版编码界面（输出槽展示原样板、样板槽锁定），
  编码后写回供应器原槽位，**不消耗空白样板**，自动切回总览。
- **右键**节点：把该样板从供应器取出入背包，总览即时刷新。
- **样板缓存**：右上角按钮打开全局缓存容器（54 格起步，自动扩页），存放暂时不用的样板；
  与 ME 网络绑定，任何一台智能样板管理终端都能读取，批量编码时也会自动取用部署。

## 终端融合

本终端与 AE2 原版样板访问终端（或其它模组的样板终端）在合成格里**合成融合**后仍是
智能终端，并获得对方的界面切换能力：标题行可来回切换，融合清单随物品保存。
<RecipeFor id="ae2intelligence:wireless_smart_pattern_access_terminal" />

**无线智能样板管理终端**需安装 AE2 无线终端库，可远程打开总览，也可装进无线通用终端。
