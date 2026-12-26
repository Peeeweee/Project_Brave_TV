# Brave TV (Android TV Browser + Wi-Fi iPhone/Laptop Remote)

A lightweight (~117 KB), TV-optimized Android TV browser built specifically for **Android TV 11** (tested on TCL Smart TV Pro, `1920x1080` @ `320 dpi`, 2 GB RAM) using Android's built-in Chromium WebView engine.

## Features
- **Authentic Brave Android Dark UI** (`assets/portal.html`) with official Brave Lion branding, Omnibox search, Top Sites (**Spotify, YouTube, Crunchyroll, Google**), and live `Trackers & ads blocked` counter.
- **TV-Reactive Spatial Navigation** (`assets/spatial_nav.js`, `assets/tv_reactive.js`) powered by [`WICG/spatial-navigation`](https://github.com/WICG/spatial-navigation) — snap cleanly across cards and buttons on desktop sites using TV remote arrows (`▲ ▼ ◀ ▶` + `OK`).
- **Centered 1080p YouTube TV & Mac Desktop Scaling** (`MainActivity.java`) — automatic 1920×1080 centered viewport for YouTube TV and ~1366px desktop scaling for Spotify, Crunchyroll, and Google.
- **Built-In Network & Cosmetic Ad-Blocker** (`AdBlocker.java`) — blocks ad/tracker domains before download and auto-skips video ads.
- **60fps Hold-to-Glide Cursor** (`SmoothCursorView.java`) — optional smooth remote cursor + real-time touch trackpad support.
- **Built-In iPhone & Laptop Wi-Fi Remote** (`TvRemoteServer.java`, `assets/remote.html`) — embedded HTTP server on port `3849` with an inline **QR code** right on the TV home screen. Open in iPhone Safari (`Share → Add to Home Screen` to save as a fullscreen PWA) or any laptop browser for live trackpad, D-pad, URL sender, and remote typing.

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
