---
navigation:
  parent: ae2intelligence:index.md
  title: Smart Pattern Encoding Terminal
  icon: ae2intelligence:smart_pattern_encoding_terminal
  position: 10
item_ids:
- ae2intelligence:smart_pattern_encoding_terminal
- ae2intelligence:wireless_smart_pattern_encoding_terminal
---

# Smart Pattern Encoding Terminal

A part that attaches to any side of an ME cable. Right-click it with an empty hand to
open the **crafting tree**: pick a target item and every way to make it (vanilla recipes
plus machine recipes gathered from EMI/JEI) unfolds into a tree — products on top,
ingredients below, with machine rows grouped by ingredient set and listing every usable
machine.

<RecipeFor id="ae2intelligence:smart_pattern_encoding_terminal" />

## Interactions

- **Left-click** a branch: choose which recipe to use for multi-recipe items; clicking a
  machine icon afterwards chooses the machine.
- **Right-click** a node: truncate or restore that branch — the core of recipe control:
  see the whole picture first, then decide what to expand.
- **Double-click** a node: encode a pattern for that product on the spot (processing
  patterns support fluid and chemical inputs).
- **Batch encode**: the pattern icon at the end of the search row generates patterns for
  every item on the tree that has none yet. Patterns always go to providers next to
  their machines — crafting patterns to providers next to molecular assemblers,
  processing patterns to providers next to the matching machine; overflow goes to the
  <ItemLink id="ae2intelligence:pattern_cache" />. If any multi-recipe item has no
  branch selected, the whole batch is refused with a list of the items awaiting a
  choice.
- **Switch terminal**: the title bar switches to the vanilla AE2 pattern encoding
  terminal (for hand-crafting custom patterns); the back button inside returns to the
  tree.

## Notes

- Recipe choices, machine choices, truncations and blacklists are shared across all
  terminals on the network.
- Works with EMI or JEI; with Applied Mekanistics installed, chemicals go straight into
  pattern inputs.

## Wireless

<RecipeFor id="ae2intelligence:wireless_smart_pattern_encoding_terminal" />

The wireless version requires AE2 Wireless Terminal Library. It links to your ME network
and opens the tree remotely, and can be installed into a Wireless Universal Terminal.
It works standalone: no wired terminal needs to be placed on the network. The tree
target and item blacklist are stored on the item itself.
