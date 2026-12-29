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

---

# GravityLauncher (Русский)

Xposed/LSPosed-модуль для Android с физикой гравитации на рабочем столе в стиле твика Graviboard.

## Возможности

- Физика иконок, папок и виджетов по данным акселерометра
- Перетаскивание и броски элементов с инерцией и вращением
- Открытие приложений и папок коротким тапом во время симуляции
- Работа внутри открытых папок
- Плавный возврат элементов на исходные места
- Аппаратный рендеринг (`RenderNode`) с поддержкой высокой герцовки (120 Гц+)

## Требования

- Android 10+ (API 29+)
- Root + LSPosed

## Установка

1. Скачайте и установите `GravityLauncher.apk`.
2. Активируйте модуль в **LSPosed Manager**.
3. В **Scope** выберите ваш лаунчер (например, `com.android.launcher`).
4. Перезапустите лаунчер или перезагрузите устройство.

## Управление

- **Двойное встряхивание** — включить / выключить гравитацию
- **Зажать и потянуть** — перетащить и бросить элемент
- **Короткий тап** — открыть приложение или папку

## Лицензия

MIT
