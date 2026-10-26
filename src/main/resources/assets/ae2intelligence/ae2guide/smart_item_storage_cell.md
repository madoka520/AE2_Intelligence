---
item_ids:
- ae2intelligence:smart_cell_housing
- ae2intelligence:smart_storage_cell_16k
- ae2intelligence:smart_storage_cell_64k
- ae2intelligence:smart_storage_cell_256k
- ae2intelligence:smart_storage_cell_1m
- ae2intelligence:misc_storage_cell
navigation:
  parent: ae2intelligence:index.md
  title: ME Smart Storage Cell
  icon: ae2intelligence:misc_storage_cell
  position: 50
---

# ME Smart Storage Cells

The network's "misc drawer" family — keeping low-quantity items from eating type slots in your main storage cells. Every tier is a **merge of native 16k storage cells**:

| Tier | Capacity | Types |
|---|---|---|
| 16k | 16,384 bytes | 63 |
| 64k | 65,536 bytes | 252 |
| 256k | 262,144 bytes | 1,008 |
| 1m | 1,048,576 bytes | 4,032 |
| 4m | 4,276,224 bytes | 16,384 |

## What it does

- **Auto-captures new types**: item types that do **not yet exist** anywhere in the network automatically enter this cell, up to the **limit** per type (default 1,000). Items already stored in the network are skipped, and amounts beyond the limit flow back to other storage.
- The **limit** defines what counts as "misc": an item whose network-wide total is below the limit belongs here; once it reaches the limit it becomes a mainstream item for your main storage.
- **Rebalance it with the ME IO Port** (place the cell into the port):
  - Direction **insert into network / pull from network**: moves items whose network total is below the limit into this cell.
  - Direction **empty to network**: moves items whose total has reached the limit back into network storage ("graduating" them).
- Regular access is unrestricted: view and withdraw the contents from any terminal at any time. The cell data uses the native AE2 format — carry it around without losing anything.

## Crafting and upgrading

- **16k tier** = cell housing + 16k storage component + smart processor.
- **Direct crafting**: the 64k / 256k tiers can also be crafted outright with a
  **[ME Smart Cell Housing](item:ae2intelligence:smart_cell_housing)** + the matching storage
  component — the smart housing is the vanilla cell housing recipe with the **bottom metal row
  replaced by amethyst shards**, and it already carries the "smart" premium, so no smart processor
  is needed (same "housing + component" convention as chemical cells). With **MEGA Cells**
  installed, the **1m** and **4m** tiers can also be crafted directly from the smart housing +
  MEGA's matching storage component.
- **One tier up** = 1 × lower-tier cell + **3 × same-tier storage components** (16k→64k uses 16k components, 64k→256k uses 64k, 256k→1m uses 256k) — the cost of each tier is strictly proportional to its bytes.
- **4m tier** = 4 × 1m cells.
- **Upgrades keep their contents**: the upgrade recipe carries the lower cell's stored items and limit setting into the new tier — fill it up, then upgrade.

## How to use

1. Craft the 16k tier and upgrade step by step (or jump straight to a higher tier).
2. Put it into a **dedicated drive** (not the same drive as your main cells — priority applies to the whole drive; the ME chest has no priority setting either), and set that drive's **priority above your main drives** (drive GUI +/- buttons, e.g. 1 while main is 0).
3. **Right-click** the cell in hand to set the limit: ±1 / ±10 / ±100 / ±1000 step buttons, or type a number and press Enter.
4. To rebalance, run the cell through an IO Port once in each direction as described above.

> **New items went to main storage instead?** Almost certainly the priority: at equal priority AE2 assigns brand-new item types by **mount order** — whichever drive joined the network first absorbs them, and this cell is never even asked. The cell cannot influence this itself (drives do not forward a cell's storage preference), so just raise the drive priority.
> A higher limit keeps more of each misc item, but reduces how many types fit — this cell is built for "many types, few of each".
