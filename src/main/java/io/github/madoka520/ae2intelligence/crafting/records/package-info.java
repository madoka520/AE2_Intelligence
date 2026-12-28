/**
 * 合成树引擎的域数据记录〔共用〕：材料键（MaterialSpec，键空间契约入口）与
 * 收割上报定义（ExternalRecipeDef/MaterialRecipeDef，含 StreamCodec）。
 * 树协议与收割载荷的"数据本体"都在这，crafting 根包只留引擎逻辑（解析结果 ResolverResult 包着
 * 引擎的 RecipeNode，在根包）。
 */
package io.github.madoka520.ae2intelligence.crafting.records;
