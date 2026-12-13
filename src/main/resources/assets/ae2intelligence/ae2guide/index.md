---
navigation:
  title: AE2 Smart Crafting
  icon: ae2intelligence:smart_pattern_encoding_terminal
  position: 70
---

# AE2 Smart Crafting

This addon provides a family of smart devices for ME networks, organizing the viewing,
selection and generation of patterns around the complete crafting tree:

- [Smart Pattern Encoding Terminal](smart_pattern_encoding_terminal.md): presents
  every way to craft a target item as a crafting tree; recipes and machines are selected
  directly on the tree, and patterns can be generated for the products in bulk.
- [Smart Pattern Access Terminal](smart_pattern_access_terminal.md): a graph overview
  of every pattern on the network, with in-place editing, extraction and cache
  management.
- [Pattern Cache](pattern_cache.md): a block that holds encoded patterns not yet
  deployed; it serves as the fallback destination of batch encoding and can be accessed
  directly.
- [ME Smart Deep Storage Cells](smart_item_storage_cell.md) (1k–256M, ten tiers):
  storage cells for low-quantity items, separated from bulk items by a quantity limit
  (Limit); suitable for tidying network storage with an IO Port.
- [Smart Processor](neural_processor.md): the core material shared by both smart
  terminals and the pattern cache.

Both smart terminals can switch to their vanilla AE2 counterparts, and each has a
wireless version (requires AE2 Wireless Terminal Library).
