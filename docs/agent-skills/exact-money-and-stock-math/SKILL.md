---
name: exact-money-and-stock-math
description: Use CurrencyMath BigDecimal/paise helpers for money and transactional updates for stock/van inventory.
---
# Exact Money & Stock Math

1. Use `CurrencyMath` (`BigDecimal` `HALF_UP`, scale 2 / paise `Long`) for totals, discounts, margins, balances, and `daily_closings`.
2. Use concurrency-safe Firestore `runTransaction` for stock (`appliedMutationKeys`) and `van_inventory` (`shouldApplyVanInventoryUpdate` with missing/`0` `updatedAtLong` fallback).
