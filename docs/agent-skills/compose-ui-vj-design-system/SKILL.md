---
name: compose-ui-vj-design-system
description: Preserve VJ Agency's dark emerald/slate hierarchy, compact diagnostic sheets, and phone/tablet responsiveness.
---
# Compose UI & VJ Design System

1. **Visual Hierarchy:** Maintain VJ Agency's emerald/slate palette across Light and Dark modes with clean spacing, `statusBarsPadding()`, and zero clipped headers or duplicate banners.
2. **Compact Diagnostics Sheet:** Keep `SyncStatusModalSheet` clean with the compact 2-button `SyncDiagnosticsUtilityRow` (`Refresh` + `Copy Info`) and bottom `Stock Alerts` + `Diagnostics` buttons. Do not re-introduce bloated `Device Compatibility` or `Older Tablet Troubleshooting` cards; keep OS/Play Services/WebView/RAM metadata inside `Copy Info`.
3. **Stable Status Pills:** Drive dashboard banners and status pills from a single settled source of truth (`evaluateDashboardSyncUiState` + `distinctUiStatusFlow`) so banners never flicker.
