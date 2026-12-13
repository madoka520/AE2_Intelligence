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

可安装在 ME 线缆任一侧的部件。空手右键打开**样板总览**：网络中的每条样板对应一个节点（图标为其产物），节点按产物所属模组分框显示，框内以「产物 → 输入」连线表示依赖关系。

<RecipeFor id="ae2intelligence:smart_pattern_access_terminal" />

## 交互

- **搜索**：标题栏的搜索框按产物名称、输入材料名称或物品 ID 过滤。
- **双击**节点：就地编辑该样板——打开 AE2 原版编码界面，输出槽显示原样板，样板槽被锁定；编码结果写回供应器的原槽位，不消耗空白样板，完成后自动返回总览。
- **右键点击**节点：将该样板从供应器中取出并放入背包，总览随即刷新。
- **样板缓存**：右上角的按钮远程打开网络上的 <ItemLink id="ae2intelligence:pattern_cache" />；网络中不存在缓存器时，按钮会标示该状态。

## 终端融合

将本终端与 AE2 原版样板访问终端（或其它模组的同类终端）在合成格中合成，即可完成**融合**：产物仍为智能终端，并可通过标题栏切换到对方的界面；融合清单保存在物品自身。

## 无线版

无线版需要 AE2 Wireless Terminal Library。它远程打开样板总览，可安装到无线通用终端中，且不依赖网络中的有线终端。

<Row>
  <Recipe id="ae2intelligence:wireless_smart_pattern_access_terminal" fallbackText="" />
  <Recipe id="ae2intelligence:upgrade_wireless_smart_pattern_access_terminal" fallbackText="" />
</Row>
