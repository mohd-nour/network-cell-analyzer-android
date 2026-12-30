# Network Cell Analyzer

An Android app that shows the mobile cell your phone is connected to, records it over time, and charts the averages.

It began as a project for the EECE 451 course at the American University of Beirut. Version 1.1 is a restoration: the same screen, with the faults fixed and support for 5G.

| Original | 1.1 | 1.1 charts |
|---|---|---|
| <img src="docs/before.png" width="250" alt="The original app, with the network name overlapping the signal reading"> | <img src="docs/after.png" width="250" alt="Version 1.1 showing live readings"> | <img src="docs/after-charts.png" width="250" alt="Version 1.1 showing four charts"> |

The screenshots use an emulator with sample history.

## What it does

- Reads signal power, network type, operator, SNR, frequency band and cell ID every 20 seconds while it is open
- Saves each reading on the phone
- Charts any time range: share of readings per operator and per network type, average SNR, and average signal power
- Works on 2G, 3G, 4G and 5G, in light and dark mode

Android only shares cell details with apps that have precise location access, so the app asks for it. It has no internet permission, and readings stay on the phone.

## What changed in 1.1

- No longer crashes when location access is missing, or when SYNC is pressed with no readings
- Records 5G, and records while on Wi-Fi
- Shows the real frequency band instead of the bandwidth
- Leaves missing SNR values out of the average
- Counts each network type and operator correctly
- Charts always match the selected dates
- Keeps the history saved by version 1.0

## Build

You need JDK 17 and the Android SDK with platform 36. Open the project in Android Studio, or run:

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The app runs on Android 8.0 and newer.

## Limits

- It only records while it is open.
- Some phones do not report SNR. The app then shows "Not reported".
- 2G and 3G have no SNR value on Android.
