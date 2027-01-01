# VJ Agency v3.0 Post-Stability Roadmap

> **Status:** Planning catalog only. Do **not** implement these features until v2.1.x sync, auth, and R8 stability gates are 100% green and approved separately.

1. **Tamil / Tanglish Voice-to-Bill (Manual Confirm Step)**
   - Voice dictation for rapid morning rush-hour item entry, always requiring an explicit tap-to-confirm review before committing to Room/outbox.
2. **Smart Morning Van Load Sheet**
   - Computed locally from 4–6 weeks of Room order/dispatch history (zero extra Firestore Spark reads) to suggest per-route crate/tray quantities.
3. **Dynamic UPI QR + 1-Tap WhatsApp Auto-Bill / Credit Reminder**
   - Exact `CurrencyMath` amount encoding in UPI deep-link QR + formatted WhatsApp receipt/credit follow-up.
4. **Crate / Tray QR Tracker & 7+ Day Pending Leak Alerts**
   - Scan/track returnable dairy crates per retailer with automated 7+ day overdue alerts.
5. **FEFO Batch Expiry & Cold-Chain Alerts**
   - First-Expired-First-Out batch tracking for curd, paneer, butter, and ice cream with near-expiry warnings.
6. **Smart Route Ordering & Optional Live Fleet GPS Map**
   - Beat-sequence optimization and optional opt-in fleet location view using existing Google Maps link/native coordinate fallbacks.
