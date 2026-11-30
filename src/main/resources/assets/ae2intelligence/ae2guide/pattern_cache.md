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

A block placed on your ME network whose own inventory stores your spare encoded patterns.

<RecipeFor id="ae2intelligence:pattern_cache" />

## Behavior

- **Fallback destination of batch encoding**: when a generated pattern has nowhere to go
  (no provider next to a matching machine, or its slots are full), it is stored in the
  pattern cache; a later batch reuses and deploys it without spending another blank
  pattern.
- **Direct access**: right-clicking opens a scrolling view that starts at 54 slots and
  grows by the page as needed. Only encoded patterns are accepted.
- **Content stays with the block**: the stored patterns are part of the block's
  inventory — breaking the block keeps them all inside the dropped item, and placing it
  restores the inventory.

## Deployment

Place the cache next to a cable to join the network. With several caches on one network,
batch encoding fills them in coordinate order. The pattern cache button on the
<ItemLink id="ae2intelligence:smart_pattern_access_terminal" /> opens it remotely.

> Batch encoding is refused outright when no pattern cache exists on the network; the
> terminal's cache button indicates this state.
