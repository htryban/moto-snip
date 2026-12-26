<img src="docs/icon.png" width="128" alt="Snip icon">

# Snip

An LSPosed module that turns Motorola's three-finger screenshot gesture into a snipping tool, like
Windows' Snipping Tool: swipe down with three fingers, the screen freezes, drag out the part you
want, and save just that. You don't have to take a full screenshot and crop it afterwards.

## What it does

- **Three-finger swipe down opens Snip instead of taking a full screenshot.** The screen freezes and
  dims with "Drag to snip".
- **Select:** drag a rectangle. Drag its corners or edges to resize it, or inside it to move it. A
  magnifier shows the pixels under your finger while you drag. Dragging outside the rectangle starts
  a new one.
- **Toolbar:**
  - **Save** writes a PNG (`Snip_yyyyMMdd_HHmmss.png`) to `Pictures/Screenshots` and also copies it to
    the clipboard (you can turn the clipboard copy off). Double-tapping inside the selection also saves.
  - **Copy** and **Share** don't add anything to the gallery.
  - **Edit** saves the snip, then opens it in Motorola's own screenshot editor, the one full screenshots
    use. Closing the editor without saving keeps the snip.
  - **Full** selects the whole screen. **✕** cancels.
- **Everything else stays stock.** Only the three-finger swipe is replaced. The power + volume keys,
  the Quick Settings tile and the three-finger-hold scrolling screenshot work as before. The lock
  screen always gets the normal screenshot.
- **Settings** (open from LSPosed): turn Snip off to get Moto's full screenshot back, and choose
  whether Save also copies to the clipboard. From adb: `adb shell settings put global trydent_snip 0`
  (`1` turns Snip back on).

### How it works

The gesture is detected in SystemUI (`com.motorola.splitscreen.SplitScreenGestureManager`), which
calls `ScreenshotHelper.takeScreenshot`. The module intercepts that call, but only when it comes from
the gesture manager, and starts Snip's activity instead. Snip then captures the screen it is on with
root `screencap`, raw, in about a quarter of a second, before showing anything.

## Requirements

- A rooted Motorola phone with LSPosed (libxposed API 102), and root (KernelSU or Magisk) for Snip
  for the screen capture
- Motorola's three-finger screenshot gesture turned on (Moto app › Gestures)
- Tested on a motorola razr fold 2026, Android 16

## Install

1. Install the APK.
2. Grant Snip root in KernelSU (or Magisk).
3. In LSPosed, enable **Snip** with the **System UI** (`com.android.systemui`) scope (and
   **Moto Actions**, `com.motorola.actions`, which covers Moto's screenshot actions on phones where
   that app handles the gesture).
4. Reboot (or restart SystemUI).

The module's messages are in LSPosed's log, tag `Snip`.

## Building

No Gradle: `./build.sh` (JDK 17+, `aapt2`, `d8`, `zipalign`, `apksigner`; paths and the signing key are
set at the top of the script) writes `build/Snip.apk`.

## License

Copyright (C) 2026 Henry Tryban

Snip is free software: you can redistribute it and/or modify it under the terms of the
[GNU General Public License, version 3](LICENSE). Anyone who shares this module or a version of it
must share its full source under the same license.

The LSPosed API sources in `app/libxposed-api` are from [libxposed](https://github.com/libxposed/api),
under Apache 2.0 (see the LICENSE file there).

### Name and icon

The license covers the code, not the Snip name or icon. If you publish a modified version, give it a
different name, icon and app ID so it isn't mistaken for this module.
