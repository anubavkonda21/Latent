# Latent

Native Android (Kotlin + Jetpack Compose) port of **Latent — Focus timer and study timelapse app**, bringing the focus camera, honest clock rules, competitive study groups, effort feed, analytics heatmap, and video export studio to Android.

## 📲 Download & Install (Android)

Anyone can download and install the ready-to-use APK directly on Android without building from source:

👉 **[Download Latent.apk (Latest Release)](https://github.com/anubavkonda21/Latent/releases/latest/download/Latent.apk)**

1. Tap the download link above on your Android phone.
2. Open the downloaded `Latent.apk` file and allow **"Install from unknown sources"** if prompted.
3. Open **Latent** and sign in with your Google account.

## Features

- **Focus Camera & Timelapse Engine (`Record`)**
  - Live CameraX preview with adaptive frame-thinning capture that condenses sessions of any length into a ~10-second storage-friendly timelapse.
  - **Screen-Awake Recording + Automatic OLED Dimming**: keeps the device awake while camera recording is active and dims to a low-power `"Tap to wake"` overlay after 12s so sessions never stop from display timeout.
  - **Camera-Off Mode**: pure focus timer canvas without camera recording; locking your phone keeps the timer running.
  - **3 Timer Modes**: Stopwatch, Goal Timer (`25m` / `50m` / `90m` / `120m`), and Pomodoro (`25/5` or `50/10` focus/break rounds).
  - **Honest Clock & Distracting App Blocker**: switching apps pauses the timer immediately (`"You left Latent · session paused at ..."`) with a 15-minute grace window; integrates with `UsageStatsManager` to detect and alert on blocked distracting apps.
  - **Custom Tags & Per-Session Visibility**: Private, Friends, or Study Group.

- **Compete & Social Accountability (`Compete`)**
  - **Live Now**: pulsing indicator showing friends currently locked in with real-time ticking session clocks.
  - **Study Group Race Chart**: cumulative weekly cubic-Bezier race curves across `S M T W T F S` (`#1` highlighted in Butter Gold `#E8C95F`).
  - **Ranked Leaderboard**: multi-color tag breakdown bars, weekly streaks, and **Nudge** buttons with in-app notification banners.
  - **Manage Study Groups**: create groups with generated invite codes, join by code, or delete groups you own.

- **Witnessed Effort Feed (`Feed`)**
  - Scrollable feed of shared timelapse sessions filtered by `All`, `Study group`, or `Friends`.
  - Looping timelapse playback with Latent sticker overlays, **Kudos** reactions, **Comments** sheets, and owner-only **Delete** option.

- **Home Screen Widgets (Android)**
  - **Latent · Focus & Streak (`2×2` resizable)**: today's focus time, daily goal, weekly streak, and quick **Start Focus** launcher.
  - **Latent · Study Group Race (`4×2` resizable)**: active group name and live Top 3 weekly leaderboard (taps straight into `Compete`).
  - **Latent · Latest Feed (`4×2` resizable)**: latest shared session, tag badge, caption, kudos, and comments (taps straight into `Feed`).

- **Track Your Proof (`Track`)**
  - **Your Numbers**: `Day`, `Week`, `Month`, and `All time` totals, stacked daily tag bar chart, 9-week consistency heatmap calendar, and weekly streak tracking (`25m/day, 3 days/week`).
  - **Your History**: profile overview, tag filters, and a 3-column 9:16 timelapse grid.

- **Google Sign-In & Security**
  - **Per-User Isolation**: Google Sign-In via Android Credential Manager + Firebase Auth; each user gets a clean canvas and isolated Cloud Firestore + local storage.
  - **Hardened Backend & App**: strict owner-only & group-member Firestore security rules, `allowBackup="false"`, `usesCleartextTraffic="false"`, `BIND_APPWIDGET`-protected widget receivers, and R8 release minification.

- **Edit & Share Studio**
  - 4-tab customization tray: **Stickers** (`Classic`, `Tag + duration`, `Duration + date`, `Duration`, `Tag`, `None`), **Timers** (`Timer`, `Stopwatch`, `Clock`, `Ring`, `None`), **Trim** (range filmstrip), and **Speed** (`0.5×–3.0×`).
  - **MP4 Export**: hardware-accelerated `MediaCodec` + `MediaMuxer` renderer burning overlays directly into 720×1280 MP4 video for **Save to Movies/Latent** or sharing anywhere via Android `ACTION_SEND`.

## Tech Stack

- Kotlin + Jetpack Compose (Material 3)
- CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)
- `MediaCodec` / `MediaMuxer` native MP4 timelapse export
- `ProcessLifecycleOwner` + `UsageStatsManager` for app-switch detection & focus shield
- `kotlinx.serialization` local JSON persistence
- Bundled typography: **Gambarino**, **Instrument Sans**, and **Commit Mono**

## Build & Run

```bash
./gradlew assembleDebug testDebugUnitTest
```
