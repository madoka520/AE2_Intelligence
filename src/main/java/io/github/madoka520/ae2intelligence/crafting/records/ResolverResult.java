package io.github.madoka520.ae2intelligence.crafting.records;

import java.util.List;

import io.github.madoka520.ae2intelligence.crafting.RecipeNode;

public record ResolverResult(RecipeNode root, List<RecipeNode> definitions) {
}
