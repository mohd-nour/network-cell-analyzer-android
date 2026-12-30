<img src="docs/hero.webp" alt="Network Cell Analyzer on several Pixel 11 Pro phones, showing the Radio, Cells, Survey and Log pages">

# Network Cell Analyzer

A field radio for your phone's mobile signal. It shows the cell you are connected to, maps signal strength as you walk, and tells you whether a change made things better.

Android 8.0 and newer. Works with any operator on 2G, 3G, 4G and 5G. No account, no ads and no internet permission.

## The four pages

| Radio | Cells | Survey | Log |
|:---:|:---:|:---:|:---:|
| <img width="180" src="docs/radio.webp" alt="Radio page: 24 hours of signal, a two-needle meter, a frequency dial and a history knob"> | <img width="180" src="docs/cells.webp" alt="Cells page: gauges for the current cell, its identity, and a bar for each neighbouring cell"> | <img width="180" src="docs/survey.webp" alt="Survey page: a walked route drawn in dots, with labels where the signal dropped and the cell changed"> | <img width="180" src="docs/log.webp" alt="Log page: two surveys compared, with a result of 10 dB better"> |
| Signal now and over time | Everything about the cell | Signal along a walk | Before and after |

**Radio** shows live signal strength and signal-to-noise ratio (SNR) on one meter, with the frequency on a tuning dial. Turn the knob to see the last hour, day or week. Touch the chart to read any moment.

**Cells** lists every measurement the phone reports for the current cell: RSRP, RSRQ, RSSI, SNR and CQI on 4G, and their equivalents on 5G and 3G. It also shows the band, channel, frequency, cell identity, estimated distance to the tower and neighbouring cells. Each SIM has its own key.

**Survey** records signal while you move, even with the screen off.

- *Route* uses GPS and draws your path. Larger dots mean a stronger signal.
- *Floor plan* works indoors. Choose a picture of the plan, then tap where you are standing.
- Labels mark where the cell changed, the network dropped to an older generation, or the signal was lost.
- An optional alarm goes off when the signal falls below the level you choose.

**Log** keeps every survey. Choose two to compare them, for example before and after moving a router or antenna. Export to CSV for spreadsheets, KML for Google Earth, or a PDF report.

<img src="docs/close.webp" alt="Close view of the two-needle meter, tuning dial, push keys and history knob">

## Reading the numbers

| Signal (dBm) | Meaning |
|---|---|
| −80 or higher | Excellent |
| −90 to −81 | Good |
| −100 to −91 | Fair |
| Below −100 | Weak |

SNR shows how clearly the signal stands out from noise and interference. A strong signal with a low SNR can still be slow.

## Privacy

Android only shares cell details with apps that have precise location access, so the app asks for it. The app has no internet permission. Readings stay on the phone unless you export them.

## Build

You need JDK 17 and the Android SDK with platform 36. Open the project in Android Studio, or run:

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The app is written in Kotlin with Jetpack Compose. The cell reader, band tables and database are in Java.

To see full pages without a mobile signal, install the debug build and open the sample screens:

```
adb shell am start -n com.example.netcellanalyzer/.SampleActivity
adb shell am start -n com.example.netcellanalyzer/.SampleActivity --es case radio
```

## History

This began as a project for the EECE 451 course at the American University of Beirut. The original code is still here, under the tag [`v1.0`](../../tree/v1.0).

| 1.0, February 2023 | 1.1, December 2026 | 2.0, December 2026 |
|:---:|:---:|:---:|
| <img src="docs/before.png" width="230" alt="The original app"> | <img src="docs/after.png" width="230" alt="Version 1.1, the same screen repaired"> | <img src="docs/radio.webp" width="230" alt="Version 2.0, the field radio"> |
| The course project | The same screen, with its faults fixed and 5G added | Rebuilt as a field radio, with surveys and comparison |

An update keeps the history saved by earlier versions.

## Credits

The typeface is [Host Grotesk](https://github.com/Element-Type/HostGrotesk), under the [SIL Open Font License](app/src/main/assets/HostGrotesk-OFL.txt).
