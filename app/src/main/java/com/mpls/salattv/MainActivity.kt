package com.mpls.salattv

import android.graphics.Color as AndroidColor
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// ---- Configuration ----------------------------------------------------------

// The scheduled adhan is the only audible media in the app.
internal const val ADHAN_VOLUME = 1.0f
private const val ADHAN_BOOST_MB = 600 // +6 dB extra boost (file is already loud-mastered)
// HD adhan (Mishary Al-Afasy, loudness-mastered) played at each prayer, 100% volume.
private const val ADHAN_URL =
    "https://github.com/izzyent101/marhaba-adhan-quran/releases/download/quran-audio/adhan.mp3"
// Keep the prayer-time visual message visible for 15 minutes.
private const val PRAYER_WINDOW_MS = 15L * 60L * 1000L
private const val UPDATE_CHECK_INTERVAL_MS = 15L * 60L * 1000L // every 15 minutes

// ---- Theme colors -----------------------------------------------------------

private val Amber = Color(0xFFE6C784)
private val AmberLight = Color(0xFFE6C784)

private val ADHAN_PRAYERS = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
private val NEXT_PRAYER_CANDIDATES = ADHAN_PRAYERS

class MainActivity : ComponentActivity() {

    private lateinit var insetsController: WindowInsetsControllerCompat

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        insetsController = WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        forceImmersive()
        setContent { MarhabaApp() }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        SettingsVisibility.reveal()
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val revealsSettings = keyCode in setOf(
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
            android.view.KeyEvent.KEYCODE_MENU)
        if (revealsSettings && !SettingsVisibility.dialogOpen) {
            SettingsVisibility.reveal()
            return true // First unhandled press reveals/focuses the settings gear.
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun forceImmersive() {
        try { insetsController.hide(WindowInsetsCompat.Type.systemBars()) } catch (_: Exception) {}
        window.decorView.postDelayed({
            try { insetsController.hide(WindowInsetsCompat.Type.systemBars()) } catch (_: Exception) {}
        }, 250)
    }

    override fun onResume() {
        super.onResume()
        UpdateChecker.refreshInstallPermission(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) forceImmersive()
    }
}

// ---- App --------------------------------------------------------------------

@Composable
fun MarhabaApp() {
    val context = LocalContext.current
    val displayPreferences = rememberDisplayPreferences()
    var prayerData by remember { mutableStateOf<PrayerData?>(null) }
    var weather by remember { mutableStateOf<WeatherData?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(Date()) }
    // End of the prayer-time visual window.
    var prayerWindowUntil by remember { mutableStateOf(0L) }

    // Clock tick (minute resolution displayed).
    LaunchedEffect(Unit) {
        while (true) { now = Date(); kotlinx.coroutines.delay(1000L) }
    }

    // Prayer data: load now, reload just after midnight, forever.
    // If a refresh fails, keep retrying every 10 minutes so the display never
    // sits on yesterday's times for a whole day.
    LaunchedEffect(Unit) {
        var lastFetchDay = -1
        while (true) {
            try {
                prayerData = PrayerRepository.fetchPrayerData()
                errorMsg = null
                lastFetchDay = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).get(Calendar.DAY_OF_YEAR)
            } catch (e: Exception) {
                if (prayerData == null) errorMsg = "Failed to load prayer times."
            }
            val fresh = lastFetchDay == Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).get(Calendar.DAY_OF_YEAR)
            val delayMs = when {
                prayerData == null -> 60_000L
                !fresh -> 10L * 60L * 1000L
                else -> millisUntilAfterMidnight()
            }
            kotlinx.coroutines.delay(delayMs)
        }
    }

    // Weather: refresh every 15 minutes.
    LaunchedEffect(Unit) {
        while (true) {
            WeatherRepository.fetch()?.let { weather = it }
            kotlinx.coroutines.delay(15L * 60L * 1000L)
        }
    }

    // Over-the-air update checks.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15_000L) // small delay after launch
            UpdateChecker.checkForUpdate(context)
            kotlinx.coroutines.delay(UPDATE_CHECK_INTERVAL_MS)
        }
    }

    // Prayer-time trigger: play the adhan and show the prayer-time message.
    val data = prayerData
    LaunchedEffect(now, data) {
        if (data == null) return@LaunchedEffect
        if (now.time >= prayerWindowUntil) {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply { time = now }
            val cur = String.format(
                Locale.US, "%02d:%02d",
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)
            )
            if (ADHAN_PRAYERS.any { data.timings[it] == cur }) {
                prayerWindowUntil = now.time + PRAYER_WINDOW_MS
            }
        }
    }

    // Is the prayer-time visual window active?
    val isPrayerWindow = now.time < prayerWindowUntil

    // Day when between sunrise and sunset (Maghrib); night otherwise.

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        NaturalSky(light = skyLight(data?.timings.orEmpty(), now), modifier = Modifier.matchParentSize(), reduceMotion = displayPreferences.value.reduceMotion)
        // Overscan-safe inset so nothing gets cropped by the TV's edge cropping.
        val hPad = maxWidth * 0.035f
        val vPad = maxHeight * 0.05f
        Box(Modifier.fillMaxSize().padding(horizontal = hPad, vertical = vPad)) {
            PremiumScreen(
                data = data,
                scheduleUnavailable = errorMsg != null,
                weather = weather,
                now = now,
                isPrayerWindow = isPrayerWindow,
                preferences = displayPreferences.value,
                onPreferences = { updated ->
                    displayPreferences.value = updated
                    context.getSharedPreferences("marhaba_display", 0).edit()
                        .putBoolean("arabic", updated.arabic)
                        .putBoolean("clock24", updated.clock24)
                        .putBoolean("reduceMotion", updated.reduceMotion)
                        .apply()
                }
            )
        }
    }
}

@Composable
internal fun WeatherIcon(kind: WeatherKind, isDay: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "weather")
    // Very subtle, slow motion.
    val rot by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(44000, easing = LinearEasing)), label = "rot"
    )
    val fall by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing)), label = "fall"
    )
    val flash by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4400, easing = LinearEasing), repeatMode = RepeatMode.Reverse), label = "flash"
    )

    val sun = Color(0xFFE6C784)
    val cloud = Color(0xFFD1D5DB)
    val rainC = Color(0xFF60A5FA)
    val snowC = Color(0xFFE5E7EB)
    val bolt = Color(0xFFE6C784)

    Canvas(modifier = modifier) {
        val w = size.width; val h = size.height
        fun drawSun(cx: Float, cy: Float, r: Float) {
            rotate(rot, pivot = Offset(cx, cy)) {
                for (i in 0 until 8) {
                    rotate(i * 45f, pivot = Offset(cx, cy)) {
                        drawLine(sun, Offset(cx, cy - r - r * 0.5f), Offset(cx, cy - r - r * 1.1f), strokeWidth = w * 0.04f, cap = StrokeCap.Round)
                    }
                }
            }
            drawCircle(sun, r, Offset(cx, cy))
        }
        fun drawCloud(cx: Float, cy: Float, s: Float, c: Color) {
            drawCircle(c, s * 0.5f, Offset(cx - s * 0.5f, cy))
            drawCircle(c, s * 0.65f, Offset(cx, cy - s * 0.15f))
            drawCircle(c, s * 0.5f, Offset(cx + s * 0.55f, cy))
            drawRect(c, topLeft = Offset(cx - s, cy), size = Size(s * 2f, s * 0.6f))
        }
        when (kind) {
            WeatherKind.CLEAR -> if (isDay) {
                drawSun(w * 0.5f, h * 0.5f, w * 0.20f)
            } else {
                drawArc(Color(0xFFE6C784), 45f, 270f, false,
                    topLeft = Offset(w * .24f, h * .18f), size = Size(w * .5f, h * .6f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w * .10f, cap = StrokeCap.Round))
                drawCircle(Color.White, w * .035f, Offset(w * .78f, h * .23f))
            }
            WeatherKind.PARTLY -> {
                drawSun(w * 0.36f, h * 0.36f, w * 0.15f)
                drawCloud(w * 0.58f, h * 0.62f, w * 0.22f, cloud)
            }
            WeatherKind.CLOUD, WeatherKind.FOG -> {
                drawCloud(w * 0.5f, h * 0.5f, w * 0.26f, cloud)
                if (kind == WeatherKind.FOG) {
                    for (i in 0 until 3) {
                        val y = h * (0.7f + i * 0.1f)
                        drawLine(cloud.copy(alpha = 0.6f), Offset(w * 0.2f, y), Offset(w * 0.8f, y), strokeWidth = w * 0.03f, cap = StrokeCap.Round)
                    }
                }
            }
            WeatherKind.RAIN -> {
                drawCloud(w * 0.5f, h * 0.42f, w * 0.24f, cloud)
                for (i in 0 until 3) {
                    val phase = (fall + i / 3f) % 1f
                    val x = w * (0.32f + i * 0.18f)
                    val y = h * (0.62f + phase * 0.28f)
                    drawLine(rainC, Offset(x, y), Offset(x, y + h * 0.10f), strokeWidth = w * 0.035f, cap = StrokeCap.Round)
                }
            }
            WeatherKind.SNOW -> {
                drawCloud(w * 0.5f, h * 0.42f, w * 0.24f, cloud)
                for (i in 0 until 3) {
                    val phase = (fall + i / 3f) % 1f
                    val x = w * (0.32f + i * 0.18f)
                    val y = h * (0.64f + phase * 0.26f)
                    drawCircle(snowC, w * 0.035f, Offset(x, y))
                }
            }
            WeatherKind.STORM -> {
                drawCloud(w * 0.5f, h * 0.40f, w * 0.24f, cloud)
                val p = Path().apply {
                    moveTo(w * 0.52f, h * 0.55f)
                    lineTo(w * 0.42f, h * 0.75f)
                    lineTo(w * 0.5f, h * 0.75f)
                    lineTo(w * 0.44f, h * 0.92f)
                    lineTo(w * 0.62f, h * 0.66f)
                    lineTo(w * 0.52f, h * 0.66f)
                    close()
                }
                drawPath(p, bolt.copy(alpha = 0.4f + 0.6f * flash))
            }
        }
    }
}

@Composable
internal fun SunriseIcon(modifier: Modifier = Modifier) {
    val c = Amber
    val transition = rememberInfiniteTransition(label = "sunrise")
    val rise by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "rise"
    )
    // Rays slowly drift around the dome; the sun itself gently rises (both subtle).
    val sweep by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(20000, easing = LinearEasing)),
        label = "sweep"
    )
    Canvas(modifier = modifier) {
        val w = size.width; val h = size.height
        val horizonY = h * 0.78f
        val cx = w * 0.5f
        val r = w * 0.16f
        // Sun sits at the horizon and rises a little (clipped, so it's a dome).
        val cy = horizonY - r * 0.30f - rise * (r * 0.26f)
        val rayGap = r * 0.32f
        val rayLen = r * 0.55f
        clipRect(left = 0f, top = 0f, right = w, bottom = horizonY) {
            // 8 rays rotating around the sun; those below the horizon are clipped away,
            // so they appear to travel around the visible half-circle (dome).
            val n = 8
            for (i in 0 until n) {
                val rad = Math.toRadians((sweep + i * (360.0 / n)))
                val dx = kotlin.math.cos(rad).toFloat()
                val dy = kotlin.math.sin(rad).toFloat()
                drawLine(
                    c,
                    Offset(cx + dx * (r + rayGap), cy + dy * (r + rayGap)),
                    Offset(cx + dx * (r + rayGap + rayLen), cy + dy * (r + rayGap + rayLen)),
                    strokeWidth = w * 0.05f, cap = StrokeCap.Round
                )
            }
            drawCircle(c, r, Offset(cx, cy))
        }
        // Horizon line drawn on top, full width.
        drawLine(c, Offset(w * 0.05f, horizonY), Offset(w * 0.95f, horizonY), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
    }
}

// ---- Live stream ------------------------------------------------------------

@OptIn(UnstableApi::class)
@Composable
internal fun StreamView(
    isPrayerWindow: Boolean,
    adhanTest: Boolean,
    onAdhanTestFinished: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val livePlayer = remember { createMakkahPlayer(context) }
    LaunchedEffect(livePlayer, lifecycleOwner) {
        try {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { LivePlaybackDiagnostics.restartRequest }.collectLatest {
                    playMakkah(livePlayer)
                }
            }
        } finally {
            livePlayer.release()
        }
    }

    // Adhan player: 100% volume at prayer time, or when the on-screen Test
    // button is pressed. Test auto-stops when the adhan audio finishes.
    val finishTest by rememberUpdatedState(onAdhanTestFinished)
    var adhanPlaying by remember { mutableStateOf(false) }
    val adhanPlayer = remember { ExoPlayer.Builder(context).build() }
    // Loudness booster attached to the adhan's audio session (+6 dB).
    val adhanBooster = remember { arrayOfNulls<LoudnessEnhancer>(1) }
    DisposableEffect(adhanPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finishTest()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { adhanPlaying = isPlaying }
            override fun onPlayerError(error: PlaybackException) { finishTest() }
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                try {
                    adhanBooster[0]?.release()
                    adhanBooster[0] = LoudnessEnhancer(audioSessionId).apply {
                        setTargetGain(ADHAN_BOOST_MB)
                        enabled = true
                    }
                } catch (_: Exception) {}
            }
        }
        adhanPlayer.addListener(listener)
        onDispose {
            adhanPlayer.removeListener(listener)
            try { adhanBooster[0]?.release() } catch (_: Exception) {}
            adhanPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> adhanPlayer.pause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val adhanActive = isPrayerWindow || adhanTest
    LaunchedEffect(adhanActive) {
        if (adhanActive) {
            try {
                adhanPlayer.setMediaItem(MediaItem.fromUri(ADHAN_URL))
                adhanPlayer.volume = ADHAN_VOLUME
                adhanPlayer.prepare()
                adhanPlayer.playWhenReady = true
                adhanPlayer.play()
            } catch (_: Exception) {}
        } else {
            try { adhanPlayer.stop(); adhanPlayer.clearMediaItems() } catch (_: Exception) {}
        }
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val video = (android.view.LayoutInflater.from(ctx).inflate(R.layout.live_video, null) as PlayerView).apply {
                    player = livePlayer
                    useController = false
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    setKeepContentOnPlayerReset(false)
                }
                BroadcastVideoFrame(ctx).apply { addView(video) }
            }
        )
        MakkahOverlay(Modifier.matchParentSize())
        if (adhanPlaying) {
            Text("Adhan  ·  الأذان", color = Amber, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .7f))
                    .padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

// ---- Helpers ----------------------------------------------------------------

internal data class NextPrayer(val name: String, val diffMs: Long)

internal fun computeNextPrayer(timings: Map<String, String>, now: Date): NextPrayer? {
    var best: NextPrayer? = null
    for (name in NEXT_PRAYER_CANDIDATES) {
        val t = timings[name] ?: continue
        val parts = t.split(":")
        if (parts.size < 2) continue
        val h = parts[0].toIntOrNull() ?: continue
        val m = parts[1].toIntOrNull() ?: continue
        val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply {
            time = now
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val diff = cal.timeInMillis - now.time
        if (diff > 0 && (best == null || diff < best!!.diffMs)) best = NextPrayer(name, diff)
    }
    if (best == null) {
        val fajr = timings["Fajr"]?.split(":")
        val h = fajr?.getOrNull(0)?.toIntOrNull()
        val m = fajr?.getOrNull(1)?.toIntOrNull()
        if (h != null && m != null) {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply {
                time = now; add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            best = NextPrayer("Fajr", cal.timeInMillis - now.time)
        }
    }
    return best
}

internal fun formatCountdown(ms: Long): String {
    val h = ms / (1000 * 60 * 60)
    val m = (ms % (1000 * 60 * 60)) / (1000 * 60)
    return "${h}h ${m}m"
}

internal fun to12Hour(time24: String?): String {
    if (time24.isNullOrBlank()) return "--:--"
    val parts = time24.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return "--:--"
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val period = if (h >= 12) "PM" else "AM"
    val h12 = h % 12
    val hh = if (h12 == 0) 12 else h12
    return String.format(Locale.US, "%d:%02d %s", hh, m, period)
}

private fun millisUntilAfterMidnight(): Long {
    val now = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago"))
    val next = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 30); set(Calendar.MILLISECOND, 0)
    }
    return (next.timeInMillis - now.timeInMillis).coerceAtLeast(60_000L)
}

private fun parseMinutes(hhmm: String?): Int? {
    if (hhmm.isNullOrBlank()) return null
    val p = hhmm.split(":")
    val h = p.getOrNull(0)?.toIntOrNull() ?: return null
    val m = p.getOrNull(1)?.toIntOrNull() ?: return null
    return h * 60 + m
}

private fun fmt(date: Date, pattern: String): String = SimpleDateFormat(pattern, Locale.US).format(date)
private fun fmtLocale(date: Date, pattern: String, locale: Locale): String = SimpleDateFormat(pattern, locale).format(date)

// Always use the restaurant's timezone, even if a TV box has a different system zone.
internal fun isRestaurantDaytime(timings: Map<String, String>, now: Date): Boolean {
    val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Chicago")).apply { time = now }
    val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val sunrise = parseMinutes(timings["Sunrise"]) ?: 6 * 60
    val sunset = parseMinutes(timings["Maghrib"]) ?: 18 * 60
    return minutes in sunrise until sunset
}
