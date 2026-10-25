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

The pattern cache is a **block placed on your ME network** — all your spare encoded
patterns live in its inventory.

## What it does

- **Fallback destination for batch encoding**: when the smart encoding terminal's
  "generate patterns" has nowhere to place a pattern (no matching machine, provider
  slots full), it goes into the pattern cache on your network; the next batch
  reuses and deploys them automatically without wasting blank patterns.
- **Right-click to open**: a scrolling view starting at 54 slots that grows
  automatically; only accepts encoded patterns — blanks and ordinary items are
  rejected.
- **It's a physical block**: the cache content is the block's own inventory — break
  it and carry the whole cabinet of patterns wherever you like.

## How to use

1. Craft one (recipe: Smart Processor + Chest + Fluix Crystal) and place it next to
   a cable to join the network.
2. Right-click to open it directly, or open it remotely via the "pattern cache"
   button on the Smart Pattern Access Terminal (the back button returns to the
   overview).
3. With several caches on one network, batch encoding fills them in coordinate
   order; with none, fallback patterns go straight to your inventory.

> The terminal's cache button shows a red hint when no pattern cache is placed on
> the network.
