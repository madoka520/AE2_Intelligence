/**
 * 合成树引擎（公共侧，客户端/服务端共用，不依赖任何客户端类）。
 * <p>
 * 归属：〔共用〕——核心服务编码终端的树；管理总览的配方类型推断（PatternTypeInference）
 * 同样消费本包索引；样板缓存数据（PatternCacheData）也放在本包。
 * <p>
 * 数据流：{@link io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver}
 * 把目标物品递归展开为多配方树（候选溯源在
 * {@link io.github.madoka520.ae2intelligence.crafting.RecipeSource}：原版配方索引 +
 * 客户端经 JEI 收割的外部机器配方；同材料的多台机器合为一个配方节点），
 * 产出的 Node 树由 {@link io.github.madoka520.ae2intelligence.crafting.TreeData}
 * 编码为 16 列分号行格式——服务端编码/客户端解码共用这一份定义。
 * <p>
 * 玩家决策持久化：按部件的截断/黑名单/选择存在部件 NBT（旧数据会迁移播种）；
 * 全局共享的配方选择/截断/样板展开存在
 * {@link io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory}（世界级存档）。
 * <p>
 * 客户端收割上报的传输定义（域记录，含编解码）：
 * {@link io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef}（外部机器配方）、
 * {@link io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef}（产出材料的配方）——
 * network 包只运输，不定义。
 */
package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
