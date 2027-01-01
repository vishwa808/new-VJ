---
name: exact-money-and-stock-math
description: Use BigDecimal/paise currency math and concurrency-safe Firestore transactions for stock and van inventory.
---
# Exact Money & Stock Math

1. **Exact Currency Math:** Always use `CurrencyMath` (`BigDecimal` `HALF_UP`, scale 2 / integer paise `Long`) for order totals, margins, partial payments, expenses, and `daily_closings` variance/reconciliation while keeping Room/Firestore `Double` fields backward-compatible.
2. **Concurrency-Safe Stock Updates:** Use `db.runTransaction` for `products` (`commitStockDeltaTransaction` with `appliedMutationKeys`) and `van_inventory` (`pushVanInventoryEntries` with `shouldApplyVanInventoryUpdate`), handling missing docs and legacy `updatedAtLong == 0L` safely without double-deducting on outbox retry.
