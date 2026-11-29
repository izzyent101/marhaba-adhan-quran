# Marhaba Prayer Display

Native Kotlin / Jetpack Compose wall display for Marhaba Grill, Minneapolis 55408.

## Marhaba 2.0

- Marhaba branding, clean prayer cards, larger Makkah view, bilingual prayer schedule, local weather and sunrise. The schedule is titled “Today’s Prayer Times for Minneapolis, MN 55408.”
- The settings gear starts hidden. Any screen tap or a remote direction/OK/Menu press reveals it and focuses it; a subsequent OK opens settings. It hides after eight seconds of inactivity. Clock/header spacing stays fixed; settings remains accessible while its dialog is open.
- The balanced header centers the logo over a fixed soft gold glow, with Gregorian/Hijri dates in English and Arabic on the left and a dedicated segmented digital clock and settings gear on the right. Scheduled prayer times, the next-prayer card and sunrise/sunset use the same segmented clock style and honor the 12/24-hour setting. Welcome copy and footer text have been removed, giving the panels more space. Settings saves Arabic prayer labels and the 12/24-hour clock on each TV. Cancel discards edits.
- The sky uses bundled real cloud footage (an approximately 80-second playback loop pre-rendered at 30 fps) and a stationary, naturally scattered star field with independent scintillation. There are no moving still images, repeating patterns, illustrated sun/moon icons, or decorative arches. A soft solar disc follows a continuous sunrise-to-sunset arc, with peach dawn, blue daylight and amber/violet dusk. Dawn and dusk blend continuously over 75 minutes around Minneapolis sunrise and sunset. Clock, prayer scheduling and midnight refresh use America/Chicago, independent of the TV box timezone.
- The live Makkah panel is the main focus, beside a single Minneapolis clock, date and next-prayer panel. A full-width row shows the five prayer times, with a gold highlight for the upcoming prayer. The stream reports its actual resolution and connection status.
- Video starts independently of prayer data and reconnects if frames stop arriving. The official broadcaster’s playback link is resolved fresh on each official attempt. The player adapts up to the broadcaster’s 1920×1080 quality, with a secondary feed available during outages. The video stays muted and uses native surface rendering.
- The gear opens a manual reconnect control and reports stream quality, buffered time, loading interruptions, and dropped frames. Reduce background motion keeps the time-based sky colors and releases the cloud decoder.
- A quiet display: continuous Quran playback, playlist fetching, progress writes, equalizer and mute controls have been removed. The live video audio track stays disabled. The only audible media is the scheduled adhan, or an explicit full-volume adhan test in Display & updates.
- Adhan remains a separate player at 100% with the existing supported-device boost. A small bilingual indicator appears only while adhan is playing. Prayer time keeps a reflection message visible for 15 minutes.
- A uniform, top-anchored video crop hides the broadcaster’s bottom reader-name/clock strip without stretching the camera picture. The native crop retains the separate video surface. Broadcast graphics that change location may need a different crop.
- Weather shows the next sunrise or sunset.
- Next prayer means Fajr, Dhuhr, Asr, Maghrib or Isha. Sunrise has its own weather-strip display. After Isha, the next Fajr estimate uses today's Fajr until the midnight refresh.

## Source and release

Active Android sources are under `app/src/main/java/com/mpls/salattv/`.
`PremiumDisplay.kt` owns the display/settings; `MainActivity.kt` owns scheduling, and `MakkahPlayback.kt` manages the live video session.
The old top-level `MainActivity.kt` is not compiled by Android.

Pushes to `main` publish a signed, non-debuggable APK. Its GitHub asset keeps the existing `app-debug.apk` filename so previously installed versions can find the update.
Keep the existing application ID and signing key for upgrade compatibility.
Devices check 15 seconds after launch and approximately every 15 minutes. An update is downloaded and verified for size, package, build number and signing key before settings offers installation. Select **Install update**, then **Continue installation** to open Android’s approval screen. An aborted or blocked installation is reported separately from a download error. A verified APK stays in the cache for retry, and Android controls permission and final approval.

## Verification

Use JDK 17, Gradle 8.7 and Android SDK 34:

```sh
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Unit tests cover next-prayer selection, timezone consistency, gradual sky transitions, missing-frame recovery, release tags and the required adhan 100% volume constant. Validate the display and remote navigation on a TV, including customization persistence and the full-volume adhan test. A successful build does not replace a physical speaker-volume check or a 24/7 soak test.

Cloud attribution and adaptation details: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
