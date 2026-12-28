/**
 * 样板缓存器方块（2026-10-13 用户定稿"加个样板缓存器的机器"）：样板缓存的
 * 实体化载体——缓存内容即方块实体自身库存（分页扩容、随 NBT 落盘），取代
 * "每网络一份 SavedData + 终端保管网络名"的旧方案（AE2 无网络 id 下的妥协，
 * collect 缺陷曾致各终端各看各的缓存）。归属：管理（样板缓存本就是管理侧附属）。
 * 方块与方块实体类型的注册在本包的 {@link io.github.madoka520.ae2intelligence.block.PatternCacheBlocks}
 * （方块物品与其它物品同表，在 registry 包）；缓存空间的容器菜单
 * {@link io.github.madoka520.ae2intelligence.block.PatternCacheMenu}（TYPE 由菜单类自己构建）
 * 也在这里——方块右键开它、它读方块实体的库存，分开放两个包会互相依赖。
 */
package io.github.madoka520.ae2intelligence.block;
