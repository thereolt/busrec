# BusRec

A clean, distraction-free Android recorder built for USB digital-out audio mixers.

## Features

- **Automatic USB mixer routing**: Detects class-compliant USB Audio inputs via `AudioDeviceCallback` and switches automatically when connected, capturing `UNPROCESSED` stereo audio in a 32-bit float pipeline where supported.
- **Live stereo volume monitor**: Calibrated `-60` to `0 dBFS` segmented L/R bargraph meters with peak-hold needles, pre-gain input peak ticks, active-only clip alerts, and a level-colored live waveform (green nominal, amber hot, red clipping only).
- **Live monitor out routing**: Listen to post-gain, post-limiter audio on Bluetooth headphones, wired headsets, or another speaker via `AudioTrack.setPreferredDevice()`, with independent monitor volume and automatic safety-mute if the output disconnects.
- **Input gain reducer & soft limiter**: Smooth zipper-free gain trim (`-36.0 dB` to `+6.0 dB`) with a studio fader, `-1/+1 dB` fine nudge controls, one-tap cut presets (`0`, `-6`, `-12`, `-18`, `-24 dB`), and an optional soft limiter (`-0.5 dB` ceiling).
- **Screen-off 2-hour recording**: Runs inside a microphone `ForegroundService` with `PARTIAL_WAKE_LOCK`, configurable session limits (`1h`, `2h`, `3h`, `No limit`), crash-safe WAV header checkpointing every 5 seconds, and optional compact M4A (AAC 256 kbps).
- **Built-in library**: Saves directly to `Music/BusRec` with in-app playback/scrubbing, sharing, renaming, and deletion.

## Building

Requires JDK 17, Android SDK 35, and Gradle 8.11+:

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

Install directly via ADB:

```bash
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
```
