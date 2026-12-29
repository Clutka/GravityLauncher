# GravityLauncher

An Android Xposed/LSPosed module that brings Graviboard-style gravity physics to your home screen.

## Features

- Accelerometer-driven gravity physics for icons, folders, and widgets
- Drag and fling items with inertia and rotation
- Launch apps and folders with a short tap while physics is active
- Works inside open folders
- Smooth return animation back to original positions
- Hardware-accelerated rendering (`RenderNode`) with high refresh rate support (120Hz+)

## Requirements

- Android 10+ (API 29+)
- Root + LSPosed

## Installation

1. Download and install `GravityLauncher.apk`.
2. Enable the module in **LSPosed Manager**.
3. Select your launcher in **Scope** (e.g., `com.android.launcher`).
4. Force stop the launcher or reboot your device.

## Controls

- **Double shake** — toggle gravity on / off
- **Touch and drag** — grab and fling an item
- **Short tap** — open app or folder

## License

MIT
