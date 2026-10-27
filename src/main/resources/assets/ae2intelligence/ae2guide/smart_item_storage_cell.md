---
item_ids:
- ae2intelligence:smart_cell_housing
- ae2intelligence:smart_storage_cell_1k
- ae2intelligence:smart_storage_cell_4k
- ae2intelligence:smart_storage_cell_16k
- ae2intelligence:smart_storage_cell_64k
- ae2intelligence:smart_storage_cell_256k
- ae2intelligence:smart_storage_cell_1m
- ae2intelligence:misc_storage_cell
- ae2intelligence:smart_storage_cell_16m
- ae2intelligence:smart_storage_cell_64m
- ae2intelligence:smart_storage_cell_256m
navigation:
  parent: ae2intelligence:index.md
  title: ME Smart Storage Cell
  icon: ae2intelligence:misc_storage_cell
  position: 50
---

# ME Smart Storage Cells

The network's "misc drawer" family — keeping low-quantity items from eating type slots in your main storage cells. Every tier is a **merge of native 16k storage cells**:

| Tier | Capacity | Item slots (bytes×8) | At Limit 1000 | At Limit 100 |
|---|---|---|---|---|
| 1k | 1,024 bytes | 8,192 | 8 types | 81 types |
| 4k | 4,096 bytes | 32,768 | 32 types | 327 types |
| 16k | 16,384 bytes | 131,072 | 131 types | 1,310 types |
| 64k | 65,536 bytes | 524,288 | 524 types | 5,242 types |
| 256k | 262,144 bytes | 2,097,152 | 2,097 types | 16,384 (cap) |
| 1m | 1,048,576 bytes | 8,388,608 | 8,388 types | 16,384 (cap) |
| 4m and up | 33M+ | 33M+ | 16,384 (cap) | 16,384 (cap) |

One rule: **item slots = bytes × 8 (types cost no bytes); type limit = item slots ÷ limit (min 1,
capped at 16,384); each type holds at most the limit** — types × limit exactly fills the cell at any
limit, so no item slots are ever wasted. **The limit can be changed any time, but raising it is auto-clamped** — the allowed maximum never
exceeds the cell's **byte budget** (1k cell ≤ 1,024, 16k ≤ 16,384, and so on), and never exceeds
item slots ÷ stored types (so the type limit never drops below what's already stored; stored items
are never affected — limit ≤ bytes also guarantees at least 8 types, so the default 1,000 is valid
even on the smallest cell); lowering it, and setting 0, are always allowed. **Limit 0 is
flush mode**: the cell takes nothing in, and the IO Port "empty to network" direction moves
everything out — **if you set it by accident, just change the limit back** (the previous value is
always within the allowed range); no need to empty the cell first. Fewer of each for more types,
more of each for depth — set it via right-click, then put the cell to work.

The 16m / 64m / 256m tiers require **MEGA Cells** (they mirror MEGA's own tier lineup; the
type count caps at 16,384 — higher tiers exist to **support a higher limit**, i.e. more of
each misc item).

## What it does

- **Auto-captures new types**: item types that do **not yet exist** anywhere in the network automatically enter this cell, up to the **limit** per type (default 1,000). Items already stored in the network are skipped, and amounts beyond the limit flow back to other storage.
- The **limit** defines what counts as "misc": an item whose network-wide total is below the limit belongs here; once it reaches the limit it becomes a mainstream item for your main storage.
- **Rebalance it with the ME IO Port** (place the cell into the port):
  - Direction **insert into network / pull from network**: moves items whose network total is below the limit into this cell.
  - Direction **empty to network**: moves items whose total has reached the limit back into network storage ("graduating" them).
- Regular access is unrestricted: view and withdraw the contents from any terminal at any time. The cell data uses the native AE2 format — carry it around without losing anything.

## Crafting and upgrading

- **Direct crafting** (the "housing + component" two-ingredient convention of chemical cells):
  1k / 4k / 16k / 64k / 256k = **[ME Smart Cell Housing](item:ae2intelligence:smart_cell_housing)** + the
  matching storage component; with **MEGA Cells** installed, the 1m / 4m tiers can also be crafted
  from the smart housing + MEGA's matching component. The smart housing is the vanilla cell housing
  recipe with the **bottom metal row replaced by amethyst shards** — the entire "smart" premium
  lives in that one material.
- **Upgrading** (the vanilla AE2 cell upgrade): lower-tier cell + **one next-tier storage
  component** → higher-tier cell, with the **old component returned** (the net cost is exactly the
  tier difference), and the cell's **stored items and limit setting carry over** — fill it up, then
  upgrade. 1k→4k→16k→64k→256k use AE2 components; with MEGA installed, 256k→1m→4m→16m→64m→256m use MEGA components.
- **Without MEGA the family tops out at 256k** — 1m and above are MEGA-class capacities (the
  same way vanilla AE2 caps at 256k and defers bigger cells to MEGA).

## How to use

1. Craft the 16k tier and upgrade step by step (or jump straight to a higher tier).
2. Put it into a **dedicated drive** (not the same drive as your main cells — priority applies to the whole drive; the ME chest has no priority setting either), and set that drive's **priority above your main drives** (drive GUI +/- buttons, e.g. 1 while main is 0).
3. **Right-click** the cell in hand to set the limit: ±1 / ±10 / ±100 / ±1000 step buttons, or type a number and press Enter.
4. To rebalance, run the cell through an IO Port once in each direction as described above.

> **New items went to main storage instead?** Almost certainly the priority: at equal priority AE2 assigns brand-new item types by **mount order** — whichever drive joined the network first absorbs them, and this cell is never even asked. The cell cannot influence this itself (drives do not forward a cell's storage preference), so just raise the drive priority.
> A higher limit keeps more of each misc item, but reduces how many types fit — this cell is built for "many types, few of each".
