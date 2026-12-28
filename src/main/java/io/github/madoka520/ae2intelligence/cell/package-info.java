/**
 * 智能深度存储元件〔共用〕：元件物品、库存引擎与 AE2 认领的处理器。
 * <p>
 * 物品和引擎互相调用（物品读写库存、处理器认领物品），所以放在一个包里：
 * {@link io.github.madoka520.ae2intelligence.cell.SmartStorageCellItem}（十档元件，单一参数 totalBytes）、
 * {@link io.github.madoka520.ae2intelligence.cell.MiscCellInventory}（扁平 KV 引擎：物品位 / 类型上限 / 被动入库与
 * IO 端口的收放规则 / 待落盘队列）、{@link io.github.madoka520.ae2intelligence.cell.MiscCellHandler}
 * （AE2 StorageCells 认领的处理器）、{@link io.github.madoka520.ae2intelligence.cell.PatternInputs}
 * （已编码样板的输入物品键集，"合成链原料不收"用）。
 * 物品登记在 registry.ModItems；数据组件在 core.ModDataComponents；大宗判定用的压缩链在 compat.MegaCompatibility。
 */
package io.github.madoka520.ae2intelligence.cell;
