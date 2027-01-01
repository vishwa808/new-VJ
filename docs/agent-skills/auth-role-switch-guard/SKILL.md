---
name: auth-role-switch-guard
description: Isolate Primary Admin, Co-Admin, and Employee scopes across shared phones and handle minimal directory docs safely.
---
# Auth & Role Switch Guard

1. Isolate `capvishwavs360d@gmail.com` (`USR-ADMIN-01`), `mlsrivijay65@gmail.com` (`USR-ADMIN-02`, Co-Admin), and `vjagencywork@gmail.com` (`USR-STAFF-01`); normalize email doc IDs to trimmed lowercase.
2. Handle minimal `authorized_emails` docs safely (`staffId`/`route`/`displayName` defaults) and surface `authorized_emails` vs `users` mismatches.
3. Never auto-logout or crash Co-Admin on optional `admin_sessions` or owner-only failures; await `upsertAdminSession` before attaching `observeOwnAdminSession`.
