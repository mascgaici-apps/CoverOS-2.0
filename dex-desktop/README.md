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

Phase 2 prototype: isolated desktop shell with adaptive app grid, app search, taskbar, application menu toggle, three persistent gradient wallpapers, and a lifecycle-aware clock. Phase 1 display inventory and explicit launch routing remain in place. No system window manager, cross-app windowing, or native Samsung DeX integration yet. Build and physical-device validation are still pending.

## Phase 2 validation checklist

- Verify the original Cover OS build and behavior are unchanged.
- Open the desktop on each system-exposed secondary display; verify actual display ID matches the selected ID.
- Test app search, menu toggle, wallpaper persistence, and clock after pause/resume.
- Test display disconnect and app launch denial; do not silently redirect to the default display.
- Verify cover and external display separately; system policy may prevent either route.
- Build the isolated APK with the repository Gradle wrapper and Android SDK 36; no device-tested APK is supplied yet.

## Phase 3: local recent launches (prototype)

The taskbar now offers a recent-launch list, limited to eight distinct launcher components started through this desktop. Entries are saved in the desktop app's private preferences and can be relaunched on the selected display. Missing components are omitted. A successful start request is not proof that the target app is running or visible.

This is not a system task switcher: it does not enumerate running apps, restore existing windows, or manage other apps' windows. Existing display routing, app search, wallpaper and clock remain in place. No changes to the original Cover OS project are required.

Validation pending: build the standalone APK, verify recent entries and persistence after restart, test relaunch on each secondary display, and verify denied/disconnected displays do not redirect to the main screen. No physical-device test or APK build has been performed for this change.

Recent history now has a confirmed clear action. It removes only the desktop's private launch history, not running apps or system tasks. Build and device validation remain pending.

## Phase 3: favorites strip

A persistent favorites strip is now shown above the app grid when at least one favorite is configured. Long-press an app tile to add or remove it; long-press a favorite tile to remove it. Favorites are stored as launcher component identifiers in the desktop app's private preferences. The app list is refreshed when the desktop resumes so removed/uninstalled entries disappear from the rendered list. This does not modify app installation state, permissions, launch routing, or the original Cover OS project.

Validation pending: compile the isolated module, verify favorite add/remove and persistence across process restart, verify package removal handling, and test launching favorites on each selected secondary display. No APK build or physical-device test has been completed.

## Phase 3: app-grid sorting

The taskbar now toggles between alphabetical order and recent desktop-launch order. The selection is saved in the desktop app's private preferences. In recent mode, the locally recorded recent-launch entries appear first and remaining matching apps follow alphabetically. Search and favorites continue to work with either ordering. This does not query or manipulate Android's system task list.

Build and physical-device validation are still pending; verify sorting persistence, search results, favorites, and relaunch behavior on the cover/external display independently.

## Isolated continuous integration

The dedicated `.github/workflows/dex-desktop-ci.yml` workflow builds this standalone module with Java 17 and Android SDK 36, runs its Android lint task, and retains the debug APK as a short-lived artifact for manual testing. It is triggered by changes under `dex-desktop/` (or the shared Gradle wrapper) and can also be started manually.

This workflow does not build, sign, publish, or replace the original Cover OS APK. The debug artifact is for prototype validation only; it is not an update-compatible release and CI/emulator success does not replace testing on the SM-F731N running One UI 7.0 and 8.5.
