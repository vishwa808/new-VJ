---
name: local-first-analytics
description: Compute agency trends, credit-risk, and morning van load suggestions locally from Room with zero Spark read spikes.
---
# Local-First Analytics

1. **Zero Extra Firestore Reads:** Compute dashboard trends, retailer credit-risk scoring, weekday/weekend demand patterns, and morning van load suggestions from local Room queries (`orders`, `payments`, `van_dispatches`) rather than adding extra Firestore listeners or `.get()` scans.
2. **Graceful Empty/Stale States:** Clearly surface when local Room history is partial (e.g., fresh reinstall prior to 30-day restore) and use `CurrencyMath` for all aggregated amounts.
