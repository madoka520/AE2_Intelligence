---
navigation:
  parent: ae2intelligence:index.md
  title: Smart Pattern Access Terminal
  icon: ae2intelligence:smart_pattern_access_terminal
  position: 20
item_ids:
- ae2intelligence:smart_pattern_access_terminal
- ae2intelligence:wireless_smart_pattern_access_terminal
---

# Smart Pattern Access Terminal

A part that attaches to any side of an ME cable. Right-click it with an empty hand to
open the **pattern overview**: every pattern on the network is a node (icon = its
product); nodes are framed by the mod their product belongs to, and "product → input"
links inside each frame represent their dependencies.

<RecipeFor id="ae2intelligence:smart_pattern_access_terminal" />

## Interactions

- **Search**: the search box in the title bar filters by product name, input material
  name or item ID.
- **Double-click** a node: edit that pattern in place — the vanilla AE2 encoding
  interface opens with the original pattern shown in the output slot and the pattern
  slots locked; the result is written back to the provider's original slot without
  consuming a blank pattern, and the overview is restored once the edit is complete.
- **Right-click** a node: take that pattern out of its provider into the inventory; the
  overview refreshes immediately.
- **Pattern cache**: the top-right button opens the
  <ItemLink id="ae2intelligence:pattern_cache" /> on the network; the button indicates
  when no cache is present.

## Terminal Fusion

Craft this terminal together with the vanilla AE2 pattern access terminal (or another
mod's equivalent) in a crafting grid to **fuse** them: the result is still a smart
terminal and can switch to the other terminal's interface from the title bar; the
fusion list is stored on the item itself.

## Wireless

The wireless version requires AE2 Wireless Terminal Library. It opens the overview
remotely, can be installed into a Wireless Universal Terminal, and does not depend on
a wired terminal on the network.

<Row>
  <Recipe id="ae2intelligence:wireless_smart_pattern_access_terminal" fallbackText="" />
  <Recipe id="ae2intelligence:upgrade_wireless_smart_pattern_access_terminal" fallbackText="" />
</Row>
