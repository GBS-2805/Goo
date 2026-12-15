# Goo

Goo is a small purple friend blob that floats over other apps on Android.

- The blob rests half tucked into any screen edge (left, right, top or bottom) as a semicircle tab.
- Drag it: it stretches and squints. Release it: it springs back and snaps to the nearest edge.
- It blinks, looks at touches, sleeps when idle and gives haptics.
- Tap it: a note card grows out of the blob. Warm-grey paper, rounded corners, a fine blue-violet dot grid, a round grey `−` handle to close, a light-grey grip to resize, pages with `+` and small arrows, and autosave on every change and on close.
- Settings: live blob preview on a fake home screen, RAMP and EYES colour rows with a custom colour picker, friend controls (Eyes, Blink rate, Sleeps when idle, Squint on drag, Follows taps, Haptics), Grain, Stretch, Give, Edge side, Size, and a Settings page with PHONE switches and a GOO row.

Kotlin, min SDK 26, target SDK 36, no network, no accounts, no GPL code.

## Build

The project is a standard Android Gradle project. Open it in Android Studio, or run:

```
./gradlew assembleDebug
```

A toolchain-only build script is also included; it uses a local JDK 17 and Android SDK:

```
./build.sh
```

The signed debug APK is written to `dist/Goo-debug.apk`.

## Use

1. Install `Goo-debug.apk`.
2. Open Goo and tap **START GOO**. Allow Goo to show over other apps when Android asks.
3. A purple blob appears at the screen edge. Drag it, tap it to open a note, and change its look in Settings.

No internet permission is requested.
