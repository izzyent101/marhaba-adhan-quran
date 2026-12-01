# Marhaba Prayer Display

Native Kotlin / Jetpack Compose wall display for Marhaba Grill, Minneapolis 55408.

## Marhaba 2.1

- Marhaba branding, clean prayer cards, larger Makkah view, bilingual prayer schedule, local weather and sunrise. The schedule is titled “Today’s Prayer Times for Minneapolis, MN 55408.”
- The settings gear starts hidden. Any screen tap or a remote direction/OK/Menu press reveals it and focuses it; a subsequent OK opens settings. It hides after eight seconds of inactivity. Clock/header spacing stays fixed; settings remains accessible while its dialog is open.
- The balanced header centers the logo over a fixed soft gold glow, with Gregorian/Hijri dates in English and Arabic on the left and a dedicated segmented digital clock and settings gear on the right. Scheduled prayer times, the next-prayer card and sunrise/sunset use the same segmented clock style and honor the 12/24-hour setting. Welcome copy and footer text have been removed, giving the panels more space. Settings saves Arabic prayer labels and the 12/24-hour clock on each TV. Cancel discards edits.
- The sky uses bundled real cloud footage (an approximately 80-second playback loop pre-rendered at 30 fps) and a stationary, naturally scattered star field with independent scintillation. There are no moving still images, repeating patterns, illustrated sun/moon icons, or decorative arches. A soft solar disc follows a continuous sunrise-to-sunset arc, with peach dawn, blue daylight and amber/violet dusk. Dawn and dusk blend continuously over 75 minutes around Minneapolis sunrise and sunset. Clock, prayer scheduling and midnight refresh use America/Chicago, independent of the TV box timezone.
- The live Makkah panel is the main focus, beside a single Minneapolis clock, date and next-prayer panel. A full-width row shows the five prayer times, with a gold highlight for the upcoming prayer. The stream reports its actual resolution and connection status.
- Video starts independently of prayer data and reconnects if frames stop arriving. The official broadcaster’s playback link is resolved fresh on each official attempt. The player adapts up to the broadcaster’s 1920×1080 quality, with a secondary feed available during outages. The video stays muted and uses native surface rendering.
- The gear opens a manual reconnect control and reports stream quality, buffered time, loading interruptions, and dropped frames. Reduce background motion keeps the time-based sky colors and releases the cloud decoder.
- A quiet display: continuous Quran playback, playlist fetching, progress writes, equalizer and mute controls have been removed. The live video audio track stays disabled. The only audible media is the scheduled adhan, or an explicit full-volume adhan test in Display & updates.
- Adhan plays at 100% app volume. Display settings can import and preview separate WAV, FLAC, AAC or MP3 recordings for Fajr and for the other four prayers. Imports stay on the TV for offline playback. The bundled Cairo field recording is used when no standard file is set. Fajr uses the standard recording until its own recording is set. The file picker can read USB on devices that expose it. A small bilingual indicator appears while the adhan plays. Prayer time keeps a reflection message visible for 15 minutes.
- A uniform, top-anchored video crop hides the broadcaster’s bottom reader-name/clock strip without stretching the camera picture. The native crop retains the separate video surface. Broadcast graphics that change location may need a different crop.
- Weather shows the next sunrise or sunset. The current Minneapolis prayer schedule is saved for same-day restarts during a connection outage.
- Next prayer means Fajr, Dhuhr, Asr, Maghrib or Isha. Sunrise has its own weather-strip display. After Isha, the next Fajr estimate uses today's Fajr until the midnight refresh.

## Source and release

Active Android sources are under `app/src/main/java/com/mpls/salattv/`.
`PremiumDisplay.kt` owns the display/settings; `MainActivity.kt` owns scheduling, and `MakkahPlayback.kt` manages the live video session.
The old top-level `MainActivity.kt` is not compiled by Android.

GitHub Actions tests, lints and builds an unsigned APK. Public releases are signed offline using the private replacement key and the checked-in public signing lineage. The legacy key was present in public history and must not be used to sign new builds. Do not add a private key or password to the repository.

For a signed build, assemble with the next numeric release code using `-PversionCode` and `-PversionName`. Use Android SDK Build Tools 36 and the private keystore:

```sh
apksigner sign --ks "$MARHABA_RELEASE_KEYSTORE" --ks-key-alias marhaba \
  --lineage signing/marhaba.lineage --rotation-min-sdk-version 28 \
  --v1-signing-enabled false --v2-signing-enabled false \
  --v3-signing-enabled true --out app-debug.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs app-debug.apk
```

Use a stock Play Protect device to validate the signed APK by upgrading from the last installed release before publishing it. Keep the `app-debug.apk` asset name and numeric release tag. The version requires Android 9 or later. Older builds match the previous certificate exactly in their in-app updater, so the first rotated build uses Android’s regular installer. Play Protect and installer approval still apply.

The display checks GitHub's latest release after launch and then about every 15 minutes. When an update is available, **View update** in settings opens its official download page. The app does not download APKs or request Android’s package-install permission.

## Verification

Use JDK 17, Gradle 8.7 and Android SDK 34:

```sh
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Unit tests cover next-prayer selection, timezone consistency, gradual sky transitions, missing-frame recovery, release tags and the required adhan 100% volume constant. Validate the display and remote navigation on a TV, including customization persistence and the full-volume adhan test. A successful build does not replace a physical speaker-volume check or a 24/7 soak test.

Cloud attribution and adaptation details: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
