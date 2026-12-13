# SMANDELAS CBT — SMAN 18 Batam

Monorepo sistem Ujian Berbasis Komputer (CBT) untuk **SMAN 18 Batam** dengan desain **Apple Light Platinum Glossy**:

## Struktur Proyek

- **`android-siswa/`** — Aplikasi ujian siswa Android (`com.smandelas.batam.cbt`) dengan WebView aman, pengawasan fokus 3 tingkat (peringatan 1–2x tercatat ke server, pelanggaran ke-3 memicu alarm & kunci perangkat), serta sinkronisasi token mapel.
- **`android-pengawas/`** — Aplikasi Android Pengawas (`com.smandelas.batam.monitor`) untuk memantau status ujian siswa real-time, melihat peringatan 1–2x dan log pelanggaran, menyalin kode buka kunci, membuka kunci siswa jarak jauh, dan menyinkronkan token mapel.
- **`cloudflare-backend/`** — Backend API & Portal Pengawas Web pada Cloudflare Workers + D1 (`src/worker.js`, `src/dashboardHtml.js`, `schema.sql`, `wrangler.jsonc`).

## Akun Uji Coba Default

- **Siswa**: NISN `5`, PIN `5`, Token Mapel `TEST123`
- **Pengawas (Web & App)**: Username `test123`, PIN `123456`

## Keamanan & Konfigurasi Lokal

- File keystore rilis (`keystore/*.jks`, `keystore/keystore.properties`) dan `.env` sengaja dikecualikan lewat `.gitignore`.
- Untuk membuild APK release Android dari repo ini, siapkan `keystore/keystore.properties` pada masing-masing folder Android sebelum menjalankan Gradle `assembleRelease` (atau jalankan `assembleDebug` untuk uji coba).
