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
open the **crafting tree**: once a target item is selected, every way to craft it
(vanilla recipes and machine recipes gathered from EMI or JEI) unfolds into a tree —
products on top, ingredients below. Machine rows are grouped by ingredient and list
every machine usable for the recipe.

<RecipeFor id="ae2intelligence:smart_pattern_encoding_terminal" />

## Interactions

- **Left-click** a branch: select one of the recipes of a multi-recipe item; a
  subsequent click on a machine icon selects the machine used by that recipe.
- **Right-click** a node: truncate or restore that branch, controlling how far the tree
  unfolds.
- **Double-click** a node: encode a pattern for that product; processing patterns
  support fluid and chemical inputs.
- **Batch encoding**: the pattern icon at the end of the search row generates patterns
  for every item on the tree that has none yet. Patterns are deposited into providers
  next to their machines — crafting patterns into providers next to molecular
  assemblers, processing patterns into providers next to the matching machine; patterns
  that cannot be placed go to the <ItemLink id="ae2intelligence:pattern_cache" />. If
  any multi-recipe item has no branch selected, the entire batch is refused and the
  items awaiting a selection are listed.
- **Switch terminal**: the switch button in the title bar opens the vanilla AE2
  pattern encoding terminal for crafting custom patterns by hand; the back button in
  that screen returns to the crafting tree.

## Notes

- Recipe choices, machine choices, truncations and blacklists are shared across all
  terminals on the network.
- Machine recipes require either EMI or JEI; with Applied Mekanistics installed,
  chemicals can be used directly as pattern inputs.

## Wireless

The wireless version requires AE2 Wireless Terminal Library. It links to an ME network
and opens the crafting tree remotely, and can be installed into a Wireless Universal
Terminal. It does not depend on a wired terminal on the network; the tree target and
the item blacklist are stored on the terminal item itself.

<Row>
  <Recipe id="ae2intelligence:wireless_smart_pattern_encoding_terminal" fallbackText="" />
  <Recipe id="ae2intelligence:upgrade_wireless_smart_pattern_encoding_terminal" fallbackText="" />
</Row>
