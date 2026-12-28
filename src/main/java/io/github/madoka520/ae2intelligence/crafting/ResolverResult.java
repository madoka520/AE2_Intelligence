package io.github.madoka520.ae2intelligence.crafting;

import java.util.List;


/** 解析结果：主树根 + 函数定义组列表 */
public record ResolverResult(RecipeNode root, List<RecipeNode> definitions) {
}
