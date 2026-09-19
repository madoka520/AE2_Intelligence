package io.github.madoka520.ae2intelligence.crafting.records;

import java.util.List;

import io.github.madoka520.ae2intelligence.crafting.RecipeNode;

/**
 * 解析结果：主树根 + 函数定义组列表 + <b>分支分页收敛回传</b>（记忆展开量超过实际
 * 总数的键 → 实际总数；部件解析后据此收敛全局记忆——超额来自"全显后继续点展开"
 * 或黑名单缩减分支，会让右键收起出现空点击，2026-09-19）
 */
public record ResolverResult(RecipeNode root, List<RecipeNode> definitions,
                             java.util.Map<String, Integer> branchTotals) {
}
