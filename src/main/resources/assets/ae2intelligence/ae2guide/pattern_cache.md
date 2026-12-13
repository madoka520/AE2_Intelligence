---
item_ids:
  - ae2intelligence:pattern_cache
navigation:
  parent: ae2intelligence:index.md
  title: Pattern Cache
  icon: ae2intelligence:pattern_cache
  position: 40
---

# Pattern Cache

A block placed on an ME network whose own inventory holds encoded patterns that are not
yet deployed.

<RecipeFor id="ae2intelligence:pattern_cache" />

## Behavior

- **Fallback destination of batch encoding**: when a generated pattern cannot be
  placed (no provider next to a matching machine, or its slots are full), it is stored
  in a pattern cache on the network; later batch encoding automatically reuses and
  deploys cached patterns without consuming another blank pattern.
- **Direct access**: right-clicking opens the cache view, which starts at 54 slots and
  grows by the page once filled. Only encoded patterns are accepted; blank patterns and
  ordinary items cannot be inserted.
- **Contents stay with the block**: the cache is the block's own inventory; breaking
  the block keeps every stored pattern inside the dropped item, and placing it again
  restores the inventory.

## Deployment

Place the cache next to a cable to connect it to the network. When several caches are
present on one network, batch encoding fills them in coordinate order. The pattern
cache button on the <ItemLink id="ae2intelligence:smart_pattern_access_terminal" />
opens the cache remotely.

> Batch encoding is refused entirely when no pattern cache exists on the network; the
> terminal's cache button indicates this state.
