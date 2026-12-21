# Z Flip5 DeX Desktop

Independent Android app prototype for a DeX-like desktop on Galaxy Z Flip5.

## Non-regression boundary

- This directory is an isolated Android project. It is not included in the existing Cover OS Gradle build.
- Do not edit `app/`, root Gradle files, existing launcher flows, Widget bridge, cover overlay, or input services for this project.
- The prototype uses public Android APIs only. It does not claim Samsung DeX compatibility or privileged system window management.
- Never silently redirect a failed secondary-display launch to the phone's main display.

## Target

- Device: Samsung Galaxy Z Flip5 SM-F731N
- OS baseline: Android 16 / One UI 8.5
- No root; no system partition modification.
- Two display targets: the built-in cover display (where Samsung permits third-party presentation/activity) and an attached external display.

## Architecture phases

1. **Display discovery and safety**: enumerate displays dynamically, classify built-in/external/presentation displays, track add/remove/change events, and require explicit target selection.
2. **Desktop shell**: desktop surface, wallpaper, app grid, dock/taskbar, clock and quick settings entry points.
3. **App launching**: launch only after checking the selected display; report policy denial rather than falling back to display 0.
4. **Windowing**: use Android's supported multi-display/freeform behavior where available. An ordinary APK cannot force arbitrary third-party apps into freely resizable windows if the firmware does not allow it.
5. **Input**: mouse, keyboard, keyboard shortcuts and touchpad mode.
6. **Device validation**: test cover display and HDMI/DP display separately on the actual SM-F731N. Emulator success is not proof of Samsung firmware support.

## Build

From the repository root:

```bash
./gradlew -p dex-desktop :app:assembleDebug
```

This app has its own Gradle settings and is not included in the root project's `settings.gradle`.

## Current status

Phase 1 prototype: independent app shell, runtime display inventory, explicit secondary-display launch request, and a five-column launcher grid. Not yet a DeX replacement; build and physical-device validation are still pending.
