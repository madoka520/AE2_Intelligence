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
  title: ME Smart Deep Storage Cell
  icon: ae2intelligence:misc_storage_cell
  position: 50
---

# ME Smart Deep Storage Cells

<Column>
  <Row>
    <ItemImage id="smart_storage_cell_1k" scale="3" />
    <ItemImage id="smart_storage_cell_4k" scale="3" />
    <ItemImage id="smart_storage_cell_16k" scale="3" />
    <ItemImage id="smart_storage_cell_64k" scale="3" />
    <ItemImage id="smart_storage_cell_256k" scale="3" />
  </Row>
  <Row>
    <ItemImage id="smart_storage_cell_1m" scale="3" />
    <ItemImage id="misc_storage_cell" scale="3" />
    <ItemImage id="smart_storage_cell_16m" scale="3" />
    <ItemImage id="smart_storage_cell_64m" scale="3" />
    <ItemImage id="smart_storage_cell_256m" scale="3" />
  </Row>
</Column>

ME Smart Deep Storage Cells are [storage cells](ae2:items-blocks-machines/storage_cells.md) aimed at **low-quantity
items**. On a conventional cell, each of the 63 type slots can end up occupied by a handful of items, eroding the
space available for bulk storage; smart cells absorb exactly those items, keeping the main storage cells clean.

They follow the standard AE2 capacity ladder of 1k through 256k storage components — extended to 1M through 256M
[MEGA Cells](https://modrinth.com/mod/megacells) components when that mod is installed — assembled with a dedicated
<ItemLink id="ae2intelligence:smart_cell_housing" />, for ten tiers in total. Like any cell, they go into an <ItemLink id="ae2:drive" /> or
<ItemLink id="ae2:chest" />.

## Behavior

The cell is governed by a configurable **quantity limit**, 1,000 by default, adjusted by right-clicking the cell
in hand. All four rules below use the limit as their decision criterion:

- **Crafting inputs are refused**: any item that appears as an input of an encoded pattern on the network
  (including fuzzy alternatives) never enters this cell — intermediates stay in the main storage where crafting
  jobs can draw on them steadily. Exception: non-consuming molds (items the machine keeps after each craft,
  such as inscriber presses) may enter this cell.
- **New type capture**: an item type not yet stored anywhere on the network enters this cell *whole* if the batch
  being inserted keeps the total below the limit; a batch that would bring the total to the limit or above is
  treated as mainstream and flows to the main storage instead. Types already stored elsewhere do not enter this
  cell.
- **Misc-versus-mainstream boundary**: an item whose network-wide total is below the limit belongs to this cell;
  once the total reaches the limit, the item is treated as mainstream and stays with the main storage.
- **IO Port sorting criterion**: with the cell placed in an <ItemLink id="ae2:io_port" />, the *extract from
  network* direction moves items whose network-wide total is below the limit into the cell, while the *empty into
  network* direction moves items whose total has reached the limit back into the network.

Access through a terminal is not subject to these rules. The cell keeps its data in the native AE2 format on the item itself, so it
can be carried around without losing its contents.

## Capacity

A smart cell's capacity is described by two values: **bytes** (as with native cells, governing the total amount of
items) and the **type limit**. Unlike the fixed 63 types of a native cell, the type limit is derived from the
configured limit:

> type limit = bytes × 8 ÷ limit (lower bound 1, upper bound 16,384)

Each type holds at most `limit` items, so the cell is filled to exactly `types × limit` at any limit — no item
slots are ever left idle.

| Tier | Bytes | Types at limit 1,000 | Types at limit 100 |
|---|---:|---:|---:|
| 1k | 1,024 | 8 | 81 |
| 4k | 4,096 | 32 | 327 |
| 16k | 16,384 | 131 | 1,310 |
| 64k | 65,536 | 524 | 5,242 |
| 256k | 262,144 | 2,097 | 16,384 |
| 1M and above | 1,048,576+ | 8,388+ | 16,384 |

Adjustment of the limit is subject to the following rules:

- The limit never exceeds the cell's **byte budget**. The type limit therefore never drops below 8, so the cell
  cannot degenerate into a single-type warehouse; the default of 1,000 is valid even on a 1k cell (1,024 bytes).
- The limit never exceeds bytes × 8 ÷ stored types. An adjustment can therefore never push the type limit below
  what is already stored; existing contents are unaffected.
- Lowering the limit, and setting it to 0, are unrestricted. At 0 the cell takes nothing in and releases
  everything, which empties it through an IO Port set to *empty into network*; if it is set to 0 by mistake, it can
  be changed back without emptying the cell first.

## Crafting

The smart cell housing is made by replacing the bottom metal row of the vanilla cell housing recipe with
<ItemLink id="minecraft:amethyst_shard" />; the cells themselves follow the *housing + storage component*
convention of other AE2 add-on cells such as Applied Mekanistics' chemical cells.

<Row>
  <RecipeFor id="ae2intelligence:smart_cell_housing" />
  <RecipeFor id="ae2intelligence:smart_storage_cell_16k" />
</Row>

Tiers of 1M and above require the corresponding MEGA Cells components:

<Row>
  <RecipeFor id="ae2intelligence:smart_storage_cell_1m" fallbackText="" />
  <RecipeFor id="ae2intelligence:misc_storage_cell" fallbackText="" />
</Row>

## Upgrading

As with native cells, combining a lower-tier cell with a next-tier storage component upgrades it to that tier,
returning the lower-tier component and leaving the net cost at exactly the tier difference; contents already on
the cell and its configured limit carry over unchanged.

<Row>
  <Recipe id="ae2intelligence:smart_storage_cell_64k" />
  <Recipe id="ae2intelligence:smart_storage_cell_256k" />
</Row>

The upgrade chain covers all ten tiers: 1k through 256k use AE2 components, while everything above 256k requires
MEGA Cells. Without MEGA Cells installed, the highest available tier is 256k, mirroring the vanilla AE2 hierarchy,
which ends at 256k and leaves larger capacities to MEGA Cells.

## Deployment

New types are assigned to the drive with the highest priority; at equal priority the network assigns them by
mount order, so a drive that mounted first absorbs them directly and this cell may never receive any. Set the
<ItemLink id="ae2:drive" /> holding these cells to a priority above that of the main storage drives (the + / −
buttons in the drive GUI), and avoid sharing a drive with main storage cells — priority applies to the whole
drive.
