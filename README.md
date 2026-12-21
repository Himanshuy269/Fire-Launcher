# FireLauncher

A lightweight, ad-free custom launcher built for **Android TV, Google TV, and Amazon Fire TV (Android 8.0+ / API 26+)**, inspired by [Unbloat-Your-TV (Lite Home)](https://github.com/imsks/Unbloat-Your-TV).

<p>
  <img src="docs/holo-ring.png" width="49%" alt="Holo Ring Theme" />
  <img src="docs/liquid-glass.png" width="49%" alt="Liquid Glass Theme" />
</p>

## Features

- **Two Themes**:
  - **Holo Ring**: 3D perspective arc over an animated starfield, dynamic app-tinted radial/floor glow, scanlines, `Orbitron` & `ShareTechMono` typography, and HUD `MENU` chip.
  - **Liquid Glass**: Drifting aurora background, time-of-day greeting, ultra-thin clock, and a magnifying translucent glass dock with a floating label.
- **Full Remote (D-Pad) & Mouse Navigation**:
  - **Left / Right**: Browse pinned favorites.
  - **OK / Select**: Launch the selected app directly (hands off immediately to the app's own splash screen).
  - **Hold OK / Menu key**: Open context menu to **Move Left**, **Move Right**, **Remove from Home**, or open **App Info**.
  - **Apps / Settings remote keys**: Open **All Apps** or **TV Settings** directly when pressed on supported remotes.
  - **Back**: Close menus, All Apps, or Notifications cleanly.
- **All Apps Grid & HDMI Inputs**: Automatically discovers installed Leanback and standard Android apps via `PackageManager` (plus HDMI/CEC inputs on Smart TVs via `TvInputManager`), seeds initial favorites automatically if needed, and lets you pin/unpin up to 8 favorites or hide/restore unwanted apps.
- **Live Status HUD, Weather, AQI & Network Pill**:
  - Displays a clickable **Wi-Fi / Ethernet** pill (`SystemStatusRepository`) to jump straight to Network Settings, plus optional **Weather** and **US AQI** indicators (via Open-Meteo, cached in `LauncherPrefs`), toggleable **12H / 24H clock**, and Holo Ring's 2-line system HUD (transport/IP, free RAM, free storage).
- **Direct TV Settings & Default Home Support**: Opens native Android TV / Google TV / Fire TV Settings directly from **Menu → Settings**, returns cleanly on **Back**, and supports setting FireLauncher as the **Default Home App** (`RoleManager` / `ACTION_HOME_SETTINGS`) on devices that expose Android's home picker.
- **Optional Home Button Redirect (Android TV, Google TV & Fire TV)**:
  - Uses an `AccessibilityService` (`HomeRedirectAccessibilityService`) to redirect stock TV launchers (including Android TV Home, Google TV Home, Fire TV Home, and OEM `CATEGORY_HOME` launchers) back to FireLauncher without disabling or modifying the stock system launcher.
  - Automatically pauses redirection while you are in System Settings, App Info, Setup, permission dialogs, Ambient Mode, or voice search.
  - Includes a **Launch on Boot** option (`BootReceiver`).
- **In-App GitHub Updater**:
  - Checks GitHub Releases directly from **Menu → Check for updates** (`UpdateRepository` & `ApkFileProvider`), guides **Install unknown apps** (`REQUEST_INSTALL_PACKAGES`) setup if needed, downloads the APK, and launches Android's `PackageInstaller`.
- **System-Wide Floating Edge Remote (Bluetooth Mouse)**:
  - Renders a minimal `4dp × 52dp` white rounded vertical handle along the right edge of the screen across apps via `FloatingRemoteService` (`TYPE_APPLICATION_OVERLAY`, inset safely for TV HDMI overscan).
  - **Hover-to-Open & 5s Auto-Hide**: Hovering over (or clicking) the thin white line expands a vertical floating remote card and automatically collapses it back after **5 seconds** of inactivity (moving across or clicking buttons resets the timer).
  - **Buttons**:
    1. **Back** (`GLOBAL_ACTION_BACK`)
    2. **Home** (`GLOBAL_ACTION_HOME`)
    3. **Play / Pause** (`MediaSessionManager` transport controls with `AudioManager.dispatchMediaKeyEvent(KEYCODE_MEDIA_PLAY_PAUSE)` fallback)
    4. **Show Player Controls** (`AccessibilityService.dispatchGesture` touchscreen tap at screen center to wake touch-aware player overlays)
    5. **Volume Up** (`AudioManager.STREAM_MUSIC`)
    6. **Volume Down** (`AudioManager.STREAM_MUSIC`)
    7. **Collapse** (collapses immediately)
  - **Draggable & Persistent**: Drag the edge line vertically along the right border to reposition it; its relative height persists across app switches, launcher restarts, reboots, and display changes.
- **Notifications Section & Yellow Menu Badge**:
  - Adds a **Notifications** section inside **Menu** backed by `LauncherNotificationListenerService` and `NotificationRepository` to view, open, dismiss individual alerts, or **Clear all**.
  - Filters out ongoing foreground services, group summaries, hidden `CATEGORY_RECOMMENDATION` entries (such as Netflix's recommendation cards), and passive `PHYSICAL_KEYBOARD` notices.
  - Displays a yellow numeric badge (`1`–`99+`) on the top-right corner of the **Menu** logo in both **Liquid Glass** and **Holo Ring** whenever active notifications are present.

## Requirements

- **Device**: Android TV, Google TV, Android TV Box, or Amazon Fire TV (Android 8.0+, API 26+)
- **PC (optional, for ADB setup)**: Android Studio or Gradle + ADB on the same Wi-Fi network

## Build & Install

```powershell
# Build compact R8-minified release APK
.\gradlew.bat assembleRelease

# Connect to your TV over ADB (replace with your TV's IP)
adb connect 192.168.1.5:5555

# Install FireLauncher
adb install -r app\build\outputs\apk\release\app-release.apk
```

Or use the included PowerShell helper (`scripts/firetv.ps1`, which builds and installs the compact release APK by default, supports `-Port` / `ip:port` for Android 11+ wireless ADB, and accepts `-Variant debug` for debug):

```powershell
.\scripts\firetv.ps1 -Action connect -Ip <TV_IP>
.\scripts\firetv.ps1 -Action install
```

## Permissions & TV Setup (Settings or ADB)

Many Android TV devices let you grant **Default Home App**, **Accessibility**, **Display over other apps**, and **Notification Access** directly in **Menu → Launcher settings**. On Fire OS or locked-down Google TV builds where Settings hides those screens, grant permissions via ADB:

1. **Default Home App (Standard Android TV, optional)**:
   - Choose **Menu → Launcher settings → Default home app**, or via ADB:
   ```powershell
   adb shell cmd package set-home-activity com.example.firelauncher/.MainActivity
   # Or via helper:
   .\scripts\firetv.ps1 -Action set-default-home
   ```
2. **Overlay Permission (`SYSTEM_ALERT_WINDOW`) — for Floating Edge Remote**:
   ```powershell
   adb shell appops set com.example.firelauncher SYSTEM_ALERT_WINDOW allow
   # Or via helper:
   .\scripts\firetv.ps1 -Action grant-overlay
   ```
3. **Accessibility Service — for Back, Home, Show Player Controls, and optional Home Redirect**:
   ```powershell
   adb shell settings put secure enabled_accessibility_services com.example.firelauncher/com.example.firelauncher.core.service.HomeRedirectAccessibilityService
   adb shell settings put secure accessibility_enabled 1
   # Or via helper (without forcing Home redirect):
   .\scripts\firetv.ps1 -Action enable-accessibility
   # Or enable both Accessibility and Home Button Redirect:
   .\scripts\firetv.ps1 -Action enable-redirect
   ```
4. **Notification Access — for Menu Badge & Notifications Section**:
   ```powershell
   adb shell cmd notification allow_listener com.example.firelauncher/com.example.firelauncher.core.service.LauncherNotificationListenerService
   # Or via helper:
   .\scripts\firetv.ps1 -Action enable-notifications
   ```

> **Platform notes**:
> - DRM-protected hardware video planes (e.g., protected playback in Netflix/Prime Video) or system/PIN overlays may render above or suppress third-party `TYPE_APPLICATION_OVERLAY` windows.
> - Android restricts third-party apps from injecting `DPAD_CENTER` key events without root/system `INJECT_EVENTS`, so some TV-only live-stream players may ignore touchscreen center taps (`dispatchGesture`) or media keys (`KEYCODE_MEDIA_PLAY_PAUSE`).
> - Running **Force Stop** on FireLauncher clears `enabled_accessibility_services` on Android until re-enabled.
> - FireLauncher never disables, uninstalls, or modifies your TV's stock launcher.

## License

Adapted from [Unbloat-Your-TV](https://github.com/imsks/Unbloat-Your-TV) (MIT License). Bundled fonts (`Orbitron`, `ShareTechMono`) are licensed under the SIL Open Font License (OFL).
