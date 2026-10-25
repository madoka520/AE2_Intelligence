---
item_ids:
- ae2intelligence:misc_storage_cell
navigation:
  parent: ae2intelligence:index.md
  icon: ae2intelligence:misc_storage_cell
  position: 50
---

# Smart Item Storage Cell

A single storage cell that is **261 merged 16k cells**: 4,276,224 bytes, 16,384 item types. It acts as the network's "misc drawer" — keeping low-quantity items from eating type slots in your main storage cells.

## What it does

- **Auto-captures new types**: item types that do **not yet exist** anywhere in the network automatically enter this cell, up to the **quantity threshold** per type (default 1,000). Items already stored in the network are skipped, and amounts beyond the threshold flow back to other storage.
- The **quantity threshold** defines what counts as "misc": an item whose network-wide total is below the threshold belongs here; once it reaches the threshold it becomes a mainstream item for your main storage.
- **Rebalance it with the ME IO Port** (place the cell into the port):
  - Direction **insert into network / pull from network**: moves items whose network total is below the threshold into this cell.
  - Direction **empty to network**: moves items whose total has reached the threshold back into network storage ("graduating" them).
- Regular access is unrestricted: view and withdraw the contents from any terminal at any time. The cell data uses the native AE2 format — carry it around without losing anything.

## How to use

1. Craft one (4 × 16k storage cells + smart processor).
2. Put it into a **dedicated drive** (not the same drive as your main cells — priority applies to the whole drive; the ME chest has no priority setting either), and set that drive's **priority above your main drives** (drive GUI +/- buttons, e.g. 1 while main is 0).
3. **Right-click** the cell in hand to set the threshold: ±1 / ±10 / ±100 / ±1000 step buttons, or type a number and press Enter.
4. To rebalance, run the cell through an IO Port once in each direction as described above.

> **New items went to main storage instead?** Almost certainly the priority: at equal priority AE2 assigns brand-new item types by **mount order** — whichever drive joined the network first absorbs them, and this cell is never even asked. The cell cannot influence this itself (drives do not forward a cell's storage preference), so just raise the drive priority.
> A higher threshold keeps more of each misc item, but reduces how many types fit — this cell is built for "many types, few of each".
