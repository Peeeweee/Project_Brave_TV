# Brave TV — Lightweight Android TV Browser & iPhone/Laptop Wi-Fi Remote

A fast, ultra-lightweight (**~397 KB** signed APK) Android TV web browser and living-room remote suite built specifically for **2 GB RAM Android TV 11** devices (developed and verified on a **TCL Smart TV Pro**, `armeabi-v7a`, `1920×1080` @ `320 dpi`), powered by Android's built-in Chromium WebView engine.

---

## Highlights & Features

### 1. Authentic Brave Android Dark UI & Offline QR Portal (`assets/portal.html`)
- Clean, matte Brave Android Dark design system (`#141519` base, `#1E2027` surfaces, `#FB542B` Brave Orange focus accent) with the official **Brave Lion** icon and Android TV Leanback banner.
- **Omnibox Search & URL Bar** (auto-routes searches to Google in normal tabs, or DuckDuckGo in Private tabs).
- **Dynamic Pinned Top Sites** (default: **Spotify, YouTube, Crunchyroll, Google**; supports up to **8 custom pins** saved persistently across reboots).
- **Continue Watching / Recent Strip** for 1-click resume of recent pages and episodes.
- **Instant Offline Vector QR Code** (`assets/qrcode.js`) right on the home screen — zero external API delay.
- **2px Top Loading Progress Bar** (Brave Orange in normal mode, Brave Private Violet in Private mode).

### 2. Authentic Brave Private / Incognito Mode
- Switches all surfaces (**TV Home Screen**, **TV Floating Toolbar**, **TV Cursor Ring**, and **iPhone/Laptop Remote**) to the matte **Brave Private** palette (`#171324` / `#211B33` / `#9B7BFF`) with the Private Mask icon.
- **Private Search:** Automatically searches via **DuckDuckGo**.
- **History Shield:** Never records visits and hides the Continue Watching strip on the TV while in a Private tab.
- **1-Tap Shred:** Clears private cache, history, and session cookies and closes all Private tabs immediately.

### 3. Heavy-Duty Ad & Popunder Blocker (`AdBlocker.java`, `assets/adhosts.txt`)
- Bundles **42,366+ ad, tracker, and streaming popunder domains** (sourced from `anudeepND/blacklist` + anime/streaming popunder networks).
- Loads asynchronously into a concurrent `O(1)` lookup set with a fast-path `Uri` host matcher (skips static `.m3u8`/`.ts`/`.mp4`/image/font fragment scans).
- **Smart Popup Filter (`onCreateWindow`):** Blocks streaming popunders while allowing legitimate user-clicked **OAuth login popups** (Google, Spotify, Crunchyroll) with an automatic Firefox Auth User-Agent on `accounts.google.com` so sign-in works cleanly.
- **1-Tap Live GitHub Updater:** Refresh the blocklist straight from GitHub onto the TV's local storage from the remote without rebuilding the APK.

### 4. TV-Optimized Site Modes
- **YouTube TV (`youtube.com/tv`):** Centered `1920×1080` native D-pad TV interface with zero mobile chrome.
- **Spotify TV (`assets/spotify_tv.js`):** Full-width search bar, removes bottom signup banner and legal/sidebar clutter, clean `90%` default TV scaling with `#1DB954` hover highlights.
- **Social TV Engine (`assets/social_tv.js`):** Optimizes **TikTok, Instagram, Facebook, and Snapchat Web** with matte dark framing, sidebar/promo removal, auto-unmute, and **`Prev / Next Reel & TikTok`** remote controls.
- **Streaming Polish (`assets/site_tv_polish.js`):** Universal cookie-consent banner killer + clean dark layout adjustments for **Crunchyroll** and **AnimePahe**.

### 5. TV Bro-Inspired `MouseEmulator` Cursor (`SmoothCursorView.java`)
- **60fps Hold-to-Glide** physics (no repeated arrow clicking) with automatic idle hide after 4.5s.
- Dispatches real Chromium 137+ `InputDevice.SOURCE_MOUSE` + `TOOL_TYPE_MOUSE` events (`ACTION_HOVER_MOVE`, `ACTION_BUTTON_PRESS/RELEASE`, `AXIS_VSCROLL` wheel scrolling for nested playlists & episode lists).
- **Fullscreen Video Control Support:** Keeps the auto-hiding cursor on top of fullscreen HTML5 video players (`customVideoView`) plus cross-origin keyboard fallbacks (`Space`, `ArrowLeft`, `ArrowRight`, `M`, `F`).

### 6. Built-In iPhone PWA & Laptop Wi-Fi Remote (`TvRemoteServer.java`, `assets/remote.html`)
- Embedded HTTP server running directly inside the TV app on **port `3849`** with a reusable 4-thread pool and `TCP_NODELAY`.
- **Zero iOS App Store Install Needed:** Scan the TV QR code with your iPhone camera → open in Safari → **Share → Add to Home Screen** to save as a fullscreen PWA with the Brave Lion icon.
- **3-Tab iPhone Bottom Bar** (`Remote`, `Media`, `Sites`) on mobile + spacious multi-column view on Laptop:
  - **Zero-Queue Coalescing Touch Trackpad** (1-finger move, tap click, **2-finger scroll**, adjustable `1.0×–4.0×` cursor speed).
  - **Tactile D-Pad** + Laptop arrow/Enter/Esc keyboard support + **Voice Search Mic**.
  - **Real TCL TV Speaker Volume** (`Vol −`, live `%`, `Vol +`, `Mute`).
  - **Video Controls & Live Scrubber** (`-10s`, `Play/Pause`, `+10s`, `+85s OP` anime intro skip, `Cinema Mode`, `Fullscreen`, live seek bar, and `Prev / Next Reel & TikTok`).
  - **Multi-Tab Switcher** (up to 4 tabs, `+ Tab`, `+ Private`, `▶` playing indicator), **Pin / Edit Pins**, **Per-Site Zoom Memory** (`90%–130%`), **Sleep Timer** (`15/30/60 min`), and **`aura kpd` / TV Home** app switcher.

---

## Project Structure

```text
Project_BraveTV/
├── AndroidManifest.xml          # Leanback Android TV manifest & queries (aura kpd)
├── build-apk.ps1                # Zero-Gradle PowerShell APK build pipeline (aapt2, javac, d8, zipalign, apksigner)
├── generate-assets.ps1          # Generates icon.png & Android TV banner.png from official Brave Lion
├── assets/
│   ├── portal.html              # Brave Android Dark / Private TV Home Screen + offline QR section
│   ├── remote.html              # iPhone PWA & Laptop Wi-Fi Remote Control UI
│   ├── adhosts.txt              # 42,337+ deduplicated ad & tracker domains
│   ├── qrcode.js                # Offline vector SVG QR generator
│   ├── spotify_tv.js            # Spotify Web living-room TV layout refinement
│   ├── social_tv.js             # TikTok, Instagram, Facebook & Snapchat TV optimizer
│   ├── site_tv_polish.js        # Cookie consent killer + Crunchyroll & AnimePahe polish
│   ├── spatial_nav.js           # WICG Spatial Navigation polyfill (optional D-Pad snap mode)
│   └── tv_reactive.js           # Spatial Navigation focus styling & arrow wiring
├── brand/
│   └── brave_lion_256.png       # Official Brave Lion logo asset
├── res/drawable/
│   ├── icon.png                 # 512×512 app icon
│   └── banner.png               # 320×180 Android TV Leanback banner
├── src/com/bravetv/apple/
│   ├── MainActivity.java        # Fullscreen multi-tab browser, toolbar, volume, scrubber, cinema & sleep timer
│   ├── SmoothCursorView.java    # 60fps hold-to-glide cursor & Chromium MouseEmulator
│   ├── AdBlocker.java           # Async O(1) 42k+ domain blocker & live GitHub updater
│   ├── BookmarksStore.java      # SharedPreferences persistence for custom pins, history & per-site zoom
│   └── TvRemoteServer.java      # Pooled TCP_NODELAY embedded HTTP remote server (:3849)
└── dist/
    └── BraveTV-Apple-1.0.0.apk  # Prebuilt signed Android TV APK
```

---

## Remote & TV Controls

| Action | TCL TV Remote | iPhone / Laptop Remote (`http://<TV_IP>:3849`) |
| :--- | :--- | :--- |
| **Move / Hover** | Hold `▲ ▼ ◀ ▶` | 1-finger slide on Trackpad (or drag on Laptop) |
| **Click** | `OK` | Tap Trackpad (or `OK` button) |
| **Scroll** | Push screen edge / `CH+` `CH-` | **2-finger swipe** on Trackpad / side `▲` `▼` |
| **Open TV Toolbar** | **Hold `BACK`** or press `INFO` | Always available in Remote UI |
| **Go Back / Exit Fullscreen** | Quick `BACK` | `Back` button (or `Esc` on Laptop) |
| **Next / Prev Reel or TikTok** | `CH+` / `CH-` | `Media` tab → `▲ Prev` / `▼ Next Reel / TikTok` |
| **Type in TV Search Box** | On-screen keyboard | `Type` bar (supports visible inputs + YouTube TV hardware keys) |

---

## Embedded Wi-Fi Remote API (`:3849`)

| Endpoint | Method | Purpose |
| :--- | :--- | :--- |
| `/` | `GET` | Serves the responsive iPhone PWA / Laptop Remote UI |
| `/api/status` | `GET` | Live JSON: `blocked`, `rules`, `isPrivate`, `volPct`, `zoom`, `cinema`, `hasVideo`, `videoTime`, `videoDuration`, `tabs`, `pins`, `history` |
| `/api/open` | `POST` | `u=<url_or_query>` (optional `newTab=1`) — also works with Apple Shortcuts **Share to Brave TV** |
| `/api/key` | `POST` | `k=UP\|DOWN\|LEFT\|RIGHT\|OK\|BACK` |
| `/api/cursor` / `/api/tap` / `/api/scroll` | `POST` | Real-time trackpad movement (`dx`, `dy`), click, and wheel scroll (`dy`) |
| `/api/text` | `POST` | `t=<text>` — types into active search input or dispatches hardware key events |
| `/api/video` / `/api/seek` | `POST` | `c=toggle\|back10\|fwd10\|skipIntro\|fullscreen\|mute\|prevFeed\|nextFeed` or `s=<seconds>` |
| `/api/volume` | `POST` | `c=up\|down\|mute` — adjusts real Android TV speaker volume |
| `/api/zoom` / `/api/cinema` | `POST` | `z=90\|100\|115\|130` (saved per site) / toggle Cinema Mode |
| `/api/tab` / `/api/shred` | `POST` | `c=new\|newPrivate\|switch\|close` (`i=<index>`) / wipe & close all Private tabs |
| `/api/pin` | `POST` | `c=add\|remove`, `u=<url>`, `t=<title>` |
| `/api/sleep` / `/api/app` / `/api/update-adblock` | `POST` | Sleep timer (`m=0\|15\|30\|60`), launch `aura`/`tvhome`, or update blocklist from GitHub |

---

## Build & Sideload (Windows + Android SDK)

### Prerequisites
- **JDK 11+** (`javac`, `keytool`)
- **Android SDK** (`build-tools`, `platforms`, `platform-tools/adb`)
- Android TV with **Developer Options → Network Debugging** enabled

### Build & Install Commands
```powershell
# 1. (Optional) Regenerate icon & Android TV banner from brand/brave_lion_256.png
powershell -ExecutionPolicy Bypass -File .\generate-assets.ps1

# 2. Build & sign the APK (outputs dist\BraveTV-Apple-1.0.0.apk)
powershell -ExecutionPolicy Bypass -File .\build-apk.ps1

# 3. Connect and sideload wirelessly to Android TV via ADB
adb connect <TV_IP>:5555
adb -s <TV_IP>:5555 install -r -g .\dist\BraveTV-Apple-1.0.0.apk
```

---

## Open-Source Credits & References
- [`truefedex/tv-bro`](https://github.com/truefedex/tv-bro) — Chromium 137+ `MouseEmulator` hover, click, and wheel scroll architecture
- [`anudeepND/blacklist`](https://github.com/anudeepND/blacklist) — Ad & tracker domain blocklist
- [`WICG/spatial-navigation`](https://github.com/WICG/spatial-navigation) — W3C Spatial Navigation polyfill
- [`kazuhikoarase/qrcode-generator`](https://github.com/kazuhikoarase/qrcode-generator) — Offline SVG QR code generator
- [`miqdadbadjuber/anti-slop`](https://github.com/miqdadbadjuber/anti-slop) — Anti-AI-slop UI design discipline
