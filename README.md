# Brave TV (Android TV Browser + iPhone/Laptop Wi-Fi Remote)

A fast, ultra-lightweight (~397 KB) Android TV browser engineered specifically for **2 GB RAM Android TV 11** devices (tested on TCL Smart TV Pro, `1920x1080` @ `320 dpi`) using Android's built-in Chromium WebView engine.

## Features
- **Authentic Brave Android Dark UI** (`assets/portal.html`) — Official Brave Lion branding, Omnibox search, customizable Top Sites (**Spotify, YouTube, Crunchyroll, Google**, plus up to 8 custom pins), **Continue Watching / Recent** strip, 2px top loading bar, and an **instant offline SVG QR code** (`assets/qrcode.js`).
- **Brave Private / Incognito Mode** — Authentic matte Brave Private palette (`#171324` / `#9B7BFF`), private search via **DuckDuckGo**, living-room history shield, zero-persistence cookies/cache, and **1-tap Shred**.
- **Heavy-Duty Ad & Popunder Blocker (`42,366+` Rules)** (`assets/adhosts.txt`, `AdBlocker.java`) — Sourced from `anudeepND/blacklist` + streaming popunder filters, async `O(1)` fast-path host matching, smart OAuth popup allowlist (supports Google & Spotify login), and **1-tap Live GitHub Blocklist Updater** on the TV.
- **TV-Optimized Streaming & Social Modes**:
  - **YouTube TV:** Pixel-perfect centered `1920x1080` native D-pad UI.
  - **Spotify TV** (`assets/spotify_tv.js`): Full-width search bar, promo banner & sidebar clutter removed, matte dark layout.
  - **TikTok, Instagram, Facebook & Snapchat** (`assets/social_tv.js`): Clean matte dark framing, sidebar/banner removal, auto-unmute, and **Prev / Next Reel & TikTok** remote controls.
  - **Crunchyroll & AnimePahe** (`assets/site_tv_polish.js`): Universal cookie-banner killer, fullscreen cursor overlay, and cross-origin player controls (`Play/Pause`, `-10s`, `+10s`, `+85s OP`, `Cinema Mode`).
- **TV Bro-Inspired `MouseEmulator` Cursor** (`SmoothCursorView.java`) — 60fps hold-to-glide cursor with real Chromium `SOURCE_MOUSE` `:hover`, clicks, and `AXIS_VSCROLL` wheel scrolling (works on top of fullscreen video too).
- **Built-In iPhone PWA & Laptop Wi-Fi Remote** (`TvRemoteServer.java`, `assets/remote.html`) — Port `3849` with reusable thread pool + `TCP_NODELAY`, zero-queue coalescing touch trackpad (1-finger move, tap click, 2-finger scroll), 3-tab iPhone bottom bar (`Remote`, `Media`, `Sites`), voice search mic, real TCL TV speaker volume, live video scrubber, multi-tab switcher (up to 4 tabs with `▶` playing indicator), per-site zoom memory, `aura kpd` app switcher, Sleep Timer, and Apple Shortcuts support.

## Build & Install (Windows + Android SDK)
```powershell
# 1. Generate icon & Android TV banner from official Brave Lion
powershell -ExecutionPolicy Bypass -File .\generate-assets.ps1

# 2. Build & sign APK (outputs to dist\BraveTV-Apple-1.0.0.apk)
powershell -ExecutionPolicy Bypass -File .\build-apk.ps1

# 3. Sideload wirelessly to Android TV via ADB
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 install -r -g .\dist\BraveTV-Apple-1.0.0.apk
```
