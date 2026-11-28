# FireLauncher

A lightweight, ad-free custom launcher built specifically for **Amazon Fire TV Stick HD (Fire OS 7 / Android 9, API 28)**, inspired by [Unbloat-Your-TV (Lite Home)](https://github.com/imsks/Unbloat-Your-TV).

<p>
  <img src="docs/holo-ring.png" width="49%" alt="Holo Ring Theme" />
  <img src="docs/liquid-glass.png" width="49%" alt="Liquid Glass Theme" />
</p>

## Features

- **Two Themes**:
  - **Holo Ring**: 3D perspective arc over an animated starfield, dynamic app-tinted radial/floor glow, scanlines, `Orbitron` & `ShareTechMono` typography, and HUD `MENU` chip.
  - **Liquid Glass**: Drifting aurora background, time-of-day greeting, ultra-thin clock, and a magnifying translucent glass dock with a floating label.
- **Full Remote (D-Pad) Navigation**:
  - **Left / Right**: Browse pinned favorites.
  - **OK / Select**: Launch the selected app directly (hands off immediately to the app's own splash screen).
  - **Hold OK / Menu key**: Open context menu to **Move Left**, **Move Right**, **Remove from Home**, or open **App Info**.
  - **Back**: Close menus or All Apps cleanly.
- **All Apps Grid**: Automatically discovers installed Leanback and standard Android apps via `PackageManager` and lets you pin/unpin up to 8 favorites.
- **Direct Fire TV Settings**: Opens `com.amazon.tv.launcher/.ui.MainSettingsActivity` directly from **Menu → Settings** and returns to FireLauncher on **Back**.
- **Optional Home Button Redirect (Fire OS 7)**:
  - Uses an `AccessibilityService` (`HomeRedirectAccessibilityService`) to redirect `com.amazon.tv.launcher/.ui.HomeActivity_vNext` back to FireLauncher without disabling or modifying Amazon's system launcher.
  - Automatically pauses redirection while you are in Fire TV Settings or App Info.
  - Includes a **Launch on Boot** option (`BootReceiver`).

## Requirements

- **Device**: Amazon Fire TV Stick HD (Fire OS 7 / Android 9, API 28+)
- **PC**: Android Studio or Gradle + ADB on the same Wi-Fi network

## Build & Install

```powershell
# Build debug APK
.\gradlew.bat assembleDebug

# Connect to your Fire TV over ADB (replace with your TV's IP)
adb connect 192.168.1.6:5555

# Install FireLauncher
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Enable Home Button Redirect (Optional, via ADB)

Fire OS 7 hides third-party accessibility services from the normal Settings UI. To enable **Home Button Redirect**:

```powershell
adb shell settings put secure enabled_accessibility_services com.example.firelauncher/com.example.firelauncher.core.service.HomeRedirectAccessibilityService
adb shell settings put secure accessibility_enabled 1
```

Then open **Menu → Launcher Settings** inside FireLauncher and toggle **Home Button Redirect** (and optionally **Launch on Boot**) to **ON**.

> **Note**: FireLauncher does not disable, uninstall, or modify Amazon's stock launcher (`com.amazon.tv.launcher`).

## License

Adapted from [Unbloat-Your-TV](https://github.com/imsks/Unbloat-Your-TV) (MIT License). Bundled fonts (`Orbitron`, `ShareTechMono`) are licensed under the SIL Open Font License (OFL).
