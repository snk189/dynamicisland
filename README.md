# Dynamic Island for Android

A Jetpack Compose Dynamic Island overlay app (`com.example.dynamicisland`) built for Android (`minSdk 28`, `targetSdk 36`, `v5.5` / `versionCode 46`), featuring live media controls, call status and audio actions, charging/battery alerts, a monochrome OLED lock-screen display, custom multi-stroke gesture shortcuts, Shizuku-based 4G/5G network switching and a local Wi-Fi OTA updater.

## Features

- **Punch-Hole & Dynamic Island Overlay** (`DynamicIslandOverlayService`, `DynamicIslandOverlay`, `NotchDetector`):
  - Automatically detects display cutout / punch-hole geometry and supports manual X/Y offset and scale adjustments.
  - Adapts across `IDLE_PILL`, `COMPACT` and `EXPANDED` states with animated glow borders (`APPLE_OLED`, `ADAPTIVE_GLOW`, `NEON_EDGE`) and automatic landscape hiding.
  - Supports single-tap to open/expand, horizontal swipe for next/previous track or tab cycling, double-tap for Gesture Pad or configured gesture actions and long-press actions.
- **Media & Call Live Activities** (`DynamicNotificationListener`, `IslandRepository`):
  - Displays active media sessions with album art, multi-color sine-wave seek scrubber, Play/Pause/Previous/Next and app custom actions.
  - Combined expanded view when both an active call and music playback are present.
  - Extracts call notifications (including `RemoteViews` mute/speaker actions) and syncs call audio state.
- **Battery & Timer Indicators** (`AodPillActivity`, `IslandRepository`):
  - Color-coded battery states: **Red** (`#FF3B30`) below `20%`, **Cyan** while charging (`20%` to `99%`) and **Green** (`#00E676`) with `"Charged"` status at `100%`.
  - Quick Hub includes a **Master Volume Slider** (Ring + Alarm control), **Torch**, **DND**, **4G/5G**, **25m Timer** and **Draw** (Gesture Pad) shortcuts.
  - **OLED Lock-Screen / Screen-Off Mode (`AodPillActivity`)**: Displays a low-brightness battery pill, normal music/call notch, or minimal monochrome black-and-white timer (`tap` to pause/resume, `double-tap` to stop, `long-press` to reset), protected by `PROXIMITY_SCREEN_OFF_WAKE_LOCK` and `Sensor.TYPE_PROXIMITY` pocket guard.
- **Custom Multi-Stroke Gesture Pad** (`GesturePadOverlay`, `GestureRecognizer`, `GestureManagerScreen`):
  - Draw custom gestures (Torch, Open App, 4G/5G Toggle, Ringer modes, Media Play/Pause, DND, Camera, Timer) with bidirectional Chamfer distance matching.
- **Shizuku 4G/5G Network Automation** (`DiUserService`, `ShizukuBridge`, `NetworkAutomationManager`, `UiTree`, `NetworkControlScreen`):
  - Uses Shizuku (`uid 2000` shell `UserService` via `IUserService.aidl`) to inspect the Settings UI tree and tap SIM / Preferred network type / 4G or 5G options without keeping an Accessibility Service enabled.
  - Falls back to `DynamicAccessibilityService` (if enabled) or opening Mobile Network Settings when Shizuku is not running.
- **Wi-Fi OTA Updater** (`ota_server.py`, `WifiOtaUpdater`, `HomeDashboardScreen`):
  - Hosts `version.json` and `app-debug.apk` on port `8765` over local Wi-Fi, checks installed vs remote `versionCode` and pulls/installs updates directly from the Home tab.

## Project Structure

```text
app/src/main/
  aidl/com/example/dynamicisland/IUserService.aidl
  AndroidManifest.xml
  kotlin/com/example/dynamicisland/
    AodPillActivity.kt
    DiApplication.kt
    MainActivity.kt
    data/
      IslandRepository.kt
      NetworkScriptPrefs.kt
    model/IslandState.kt
    service/
      DiUserService.kt
      DynamicAccessibilityService.kt
      DynamicIslandOverlayService.kt
      DynamicNotificationListener.kt
      NetworkAutomationManager.kt
      ShizukuBridge.kt
      UiTree.kt
    ui/
      apps/        (AppMuteScreen, NotifAppsScreen)
      gestures/    (GestureManagerScreen)
      island/      (DynamicIslandOverlay, GesturePadOverlay)
      main/        (HomeDashboardScreen)
      network/     (NetworkControlScreen)
      settings/    (NotchSettingsScreen)
    util/          (GestureRecognizer, NotchDetector, WifiOtaUpdater)
  res/
ota_server.py
```

## Build & Wi-Fi OTA Usage

1. **Build Debug APK:**
   ```powershell
   .\gradlew.bat assembleDebug --no-daemon
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`

2. **Serve APK over Wi-Fi (optional):**
   ```powershell
   python ota_server.py
   ```
   In the app's **Home** tab, tap **Check Wi-Fi** and **Pull** to download and install new builds over your local network.

## Shizuku Setup (for 4G/5G Auto-Toggle)

1. Install and start **Shizuku** via **Wireless Debugging** in Android Developer Options.
2. Open **Dynamic Island > Network Script Setup** and tap **Grant Permission**.
3. Configure **SIM Card Name**, **Network Mode Menu Name** and **4G/5G Option** labels if your device's Settings wording differs.
