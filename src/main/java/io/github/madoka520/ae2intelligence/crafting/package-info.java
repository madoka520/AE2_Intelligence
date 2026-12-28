/**
 * 合成树引擎（公共侧，客户端 / 服务端共用，不依赖任何客户端类）。
 * <p>
 * 数据流：{@link io.github.madoka520.ae2intelligence.crafting.RecipeTreeResolver}
 * 把目标键（物品或材料）递归展开为多配方树；候选来自
 * {@link io.github.madoka520.ae2intelligence.crafting.RecipeSource}
 * （原版配方索引 + 客户端经查看器收割的外部机器配方；剔除 / 去重规则在
 * {@link io.github.madoka520.ae2intelligence.crafting.CandidateFilters}）；
 * 产出的节点树由 {@link io.github.madoka520.ae2intelligence.crafting.TreeData}
 * 编码为 17 列分号行（服务端编码 / 客户端解码共用这一份定义）。
 * <p>
 * 玩家决策的权威是 {@link io.github.madoka520.ae2intelligence.crafting.SmartTreeMemory}
 * （世界级存档：配方选择 / 机器选择 / 截断 / 样板展开 / 机器黑名单），部件 NBT 只是镜像。
 * 管理总览的配方类型推断（PatternTypeInference）同样消费本包的配方索引。
 * <p>
 * 客户端收割上报的域记录（含编解码）：
 * {@link io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef}（外部机器配方）、
 * {@link io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef}（产出材料的配方）——
 * network 包只运输，不定义。
 */
package io.github.madoka520.ae2intelligence.crafting;

import io.github.madoka520.ae2intelligence.crafting.records.MaterialRecipeDef;
import io.github.madoka520.ae2intelligence.crafting.records.ExternalRecipeDef;
