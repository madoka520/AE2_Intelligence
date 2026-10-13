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

<RecipeFor id="ae2intelligence:smart_pattern_access_terminal" />

A part that attaches to any side of an ME cable. Right-click it with an empty hand to
open the **pattern overview**: every pattern in the network is a node (icon = its
product), framed by the mod its product belongs to, with "product → input" links
drawn inside each frame.

## What you can do on the overview

- **Search**: the search box in the title bar filters by product name, input material
  name or item ID.
- **Double-click** a node: edit that pattern in place — the vanilla AE2 encoding UI
  opens (output slot shows the original pattern, pattern slots locked); encoding
  writes back to the provider's original slot **without consuming a blank pattern**,
  then automatically returns to the overview.
- **Right-click** a node: take that pattern out of its provider into your inventory;
  the overview refreshes instantly.
- **Pattern cache**: the top-right button opens the **pattern cache block** on your
  network (54 slots and grows automatically) that stores spare patterns; batch
  encoding reuses them automatically, and you get a hint if none is placed.

## Terminal fusion

Craft this terminal together with the vanilla AE2 pattern access terminal (or another
mod's) in a crafting grid to **fuse** them: the result is still a smart terminal and
gains the ability to switch to the other terminal's UI from the title bar; the fusion
list travels with the item.
<RecipeFor id="ae2intelligence:wireless_smart_pattern_access_terminal" />

The **Wireless Smart Pattern Access Terminal** requires AE2 Wireless Terminal Library;
it opens the overview remotely and can be installed into a Wireless Universal
Terminal.
