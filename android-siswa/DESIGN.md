# SMANDELAS Exam — Design System (Apple Platinum Gloss)

## Direction
- **Mode:** Operate (Supervised High-School CBT Browser & Monitor)
- **Visual World:** Apple Light Platinum / Grouped Porcelain (`#F2F2F7` canvas, `#FFFFFF` -> `#F7F7FA` glossy specular surfaces with `1dp` `#E5E5EA` hairlines, `#1C1C1E` primary ink, `#007AFF` Apple Blue accent).
- **Typography:** Bundled `Inter` (`400`, `500`, `600`) across the global theme (`@font/app_sans`) to override OEM device fonts, plus `JetBrains Mono` (`@font/jetbrains_mono_medium`) for tabular timers, tokens, and 6-digit codes.
- **Branding:** Official transparent SMAN 18 Batam crest (`logo_sman18_crest.png`) on clean light squircle launcher icons (`#FAFAFC`).
- **Spacing & Radii:** 4px/dp grid (`4, 8, 12, 16, 20, 24, 32, 48`), nested radii (`16dp` / `20dp` outer cards, `10dp` / `12dp` inputs and glossy buttons).

## Escalation States
- **Warning 1–2 (`#C2410C` / `#92400E` Amber):** Reported immediately to Dashboard Pengawas (`status="WARNING"`), dismissible (`Tutup & lanjut`), no alarm.
- **Warning 3 (`#DC2626` / `#991B1B` Red):** Locks exam (`status="LOCKED"`), sounds forced 80% `STREAM_ALARM` security siren, requires 6-digit supervisor unlock code or remote unlock.
