---
name: auth-role-switch-guard
description: Enforce strict role/scope isolation across Primary Admin, Co-Admin, and Employee accounts on shared phones.
---
# Auth & Role Switch Guard

1. **Role Matrix:**
   - Primary Admin: `capvishwavs360d@gmail.com` (`USR-ADMIN-01`, `ADMIN` / `admin`, `isBootstrappedAdmin()`).
   - Co-Admin: `mlsrivijay65@gmail.com` (`USR-ADMIN-02`, `ADMIN` / `admin`, `isAgencyAdmin()` — NOT `isBootstrappedAdmin()`).
   - Employee: `vjagencywork@gmail.com` (`USR-STAFF-01`, `STAFF` / `employee`, route-scoped).
2. **Email Normalization:** Always normalize email doc IDs and comparisons with `.trim().lowercase()`.
3. **Minimal Doc Defaults & Mismatch Surfacing:** `observeSelfAuthorizedEmail` and `mergeDirectoryRecords` must handle minimal `authorized_emails` docs (missing `staffId`, `route`, `displayName`) with safe defaults. If `authorized_emails` and `users` disagree on `role` or `isActive`/`active`, log and surface a clear `Role/status mismatch for '<email>'` error.
4. **Co-Admin Session Safety:** Never attach `observeOwnAdminSession(sid)` before `upsertAdminSession(session)` commits, and never treat a transient `PERMISSION_DENIED` listener error as `onRevoked()`. Only force-logout when `doc.exists() && status == "REVOKED"`.
5. **Cold-Start & Shared-Phone Isolation:** Never auto-login on cold start, never auto-launch Google picker, and never reuse an Employee's `FirebaseAuth` token for Admin (or vice versa).
