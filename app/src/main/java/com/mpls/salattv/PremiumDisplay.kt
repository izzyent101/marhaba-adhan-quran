package com.mpls.salattv

import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

private val Gold = Color(0xFFE6C784)
private val Ink = Color(0xFF081823)
private val Cream = Color(0xFFF5F0E5)
private val Muted = Color(0xFFBCCAD1)

internal data class DisplayPreferences(
    val arabic: Boolean = true,
    val clock24: Boolean = false,
    val reduceMotion: Boolean = false
)

@Composable
internal fun rememberDisplayPreferences(): MutableState<DisplayPreferences> {
    val context = LocalContext.current
    return remember {
        val saved = context.getSharedPreferences("marhaba_display", 0)
        mutableStateOf(DisplayPreferences(
            arabic = saved.getBoolean("arabic", true),
            clock24 = saved.getBoolean("clock24", false),
            reduceMotion = saved.getBoolean("reduceMotion", false)
        ))
    }
}

@Composable
internal fun PremiumScreen(
    data: PrayerData?, scheduleUnavailable: Boolean, weather: WeatherData?, now: Date,
    isPrayerWindow: Boolean,
    preferences: DisplayPreferences, onPreferences: (DisplayPreferences) -> Unit
) {
    var settingsOpen by remember { mutableStateOf(false) }
    var testingAdhan by remember { mutableStateOf(false) }
    val timings = data?.timings.orEmpty()
    val next = computeNextPrayer(timings, now)
    val sunSetting = isRestaurantDaytime(timings, now)
    val gearFocus = remember { FocusRequester() }
    val controlsVisible = SettingsVisibility.visible
    LaunchedEffect(SettingsVisibility.lastInteraction, settingsOpen) {
        if (!settingsOpen && SettingsVisibility.visible) {
            kotlinx.coroutines.delay(8000)
            SettingsVisibility.visible = false
        }
    }
    LaunchedEffect(controlsVisible, settingsOpen) {
        if (controlsVisible && !settingsOpen) {
            withFrameNanos { }
            gearFocus.requestFocus()
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.fillMaxWidth().height(80.dp)) {
            Column(Modifier.align(Alignment.CenterStart).widthIn(max = 290.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                fun date(pattern: String, locale: Locale) = SimpleDateFormat(pattern, locale).apply {
                    timeZone = TimeZone.getTimeZone("America/Chicago")
                }.format(now)
                Text(date("EEEE, MMMM d, yyyy", Locale.US), color = Cream, fontSize = 12.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1)
                Text(date("EEEE، d MMMM yyyy", Locale.forLanguageTag("ar")), color = Cream.copy(alpha = .88f),
                    fontSize = 13.sp, maxLines = 1)
                if (data != null) {
                    Text("${data.hijriDay} ${data.hijriMonthEn} ${data.hijriYear}", color = Gold,
                        fontSize = 10.sp, maxLines = 1)
                    val arabicNumbers = java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("ar")).apply {
                        isGroupingUsed = false
                    }
                    Text("${arabicNumbers.format(data.hijriDay)} ${data.hijriMonthAr} ${data.hijriYear.map { if (it in '0'..'9') ('٠'.code + it.digitToInt()).toChar() else it }.joinToString("")} هـ",
                        color = Gold.copy(alpha = .88f), fontSize = 12.sp, maxLines = 1)
                }
            }
            Box(Modifier.align(Alignment.Center).width(230.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val center = Offset(size.width / 2, size.height / 2)
                    val radius = size.height * .49f
                    withTransform({ scale(size.width / size.height, 1f, center) }) {
                        drawCircle(Brush.radialGradient(listOf(
                            Gold.copy(alpha = .15f), Gold.copy(alpha = .055f), Color.Transparent),
                            center = center, radius = radius), radius = radius, center = center)
                    }
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .045f), Color.Transparent),
                        center = center, radius = radius), radius = radius, center = center)
                }
                Image(painterResource(R.drawable.marhaba_logo), "Marhaba Grill",
                    Modifier.width(160.dp).fillMaxHeight(), contentScale = ContentScale.Fit)
            }
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(horizontalAlignment = Alignment.End) {
                    DigitalClock(now, preferences.clock24)
                    Text("MINNEAPOLIS LOCAL TIME", color = Cream.copy(alpha = .85f), fontSize = 8.sp,
                        letterSpacing = 1.3.sp, maxLines = 1)
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (controlsVisible) SettingsGear(gearFocus, onClick = { settingsOpen = true })
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(
            listOf(Color.Transparent, Gold.copy(alpha = .5f), Color.Transparent))))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    StreamView(isPrayerWindow, testingAdhan, onAdhanTestFinished = { testingAdhan = false })
                }
                Row(Modifier.fillMaxWidth().height(60.dp).panel().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    WeatherIcon(weather?.kind ?: WeatherKind.CLOUD, weather?.isDay ?: true, Modifier.size(34.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(weather?.let { "${it.tempF}°F  ·  ${it.condition}" } ?: "Weather updating…",
                            color = Cream, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("MINNEAPOLIS", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                    SunriseIcon(Modifier.size(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (sunSetting) "SUNSET" else "SUNRISE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                        SegmentedTime(formatDisplayTime(timings[if (sunSetting) "Maghrib" else "Sunrise"], preferences.clock24),
                            height = 20.dp, active = Gold)
                    }
                }
            }
            Column(Modifier.weight(.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.fillMaxWidth().weight(1.18f).panel(highlight = true).padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.Center) {
                    Text(if (isPrayerWindow) "TIME FOR PRAYER" else "NEXT PRAYER", color = Gold,
                        fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isPrayerWindow) "Prayer time" else next?.name ?: "Minneapolis",
                            color = Cream, fontSize = 34.sp, fontFamily = FontFamily.Serif,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (!isPrayerWindow && next != null) {
                            SegmentedTime(formatDisplayTime(timings[next.name], preferences.clock24),
                                height = 28.dp, active = Gold)
                        }
                    }
                    val detail = when {
                        isPrayerWindow -> "حان وقت الصلاة"
                        next != null -> "Begins in ${formatCountdown(next.diffMs)}"
                        scheduleUnavailable -> "Prayer times temporarily unavailable"
                        else -> "Loading today’s prayer times…"
                    }
                    Text(detail, color = Muted, fontSize = 12.sp, maxLines = 1)
                }
                Column(Modifier.fillMaxWidth().weight(2f).panel().padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Column(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp)) {
                        Text("Today’s Prayer Times", color = Cream, fontFamily = FontFamily.Serif,
                            fontSize = 18.sp, maxLines = 1)
                        Text("for Minneapolis, MN 55408", color = Muted, fontSize = 10.sp, maxLines = 1)
                    }
                    val names = listOf("Fajr" to "الفجر", "Dhuhr" to "الظهر", "Asr" to "العصر", "Maghrib" to "المغرب", "Isha" to "العشاء")
                    names.forEach { (name, ar) ->
                        val selected = next?.name == name
                        Row(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(Brush.horizontalGradient(listOf(
                                Gold.copy(alpha = if (selected) .19f else .015f),
                                Color.White.copy(alpha = if (selected) .06f else .035f))))
                            .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(3.dp).height(18.dp).background(if (selected) Gold else Color.Transparent))
                            Spacer(Modifier.width(9.dp))
                            Text(name, color = if (selected) Gold else Cream, fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (preferences.arabic) Text(ar, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
                            SegmentedTime(formatDisplayTime(timings[name], preferences.clock24),
                                height = 22.dp, active = if (selected) Gold else Cream)
                        }
                    }
                }
            }
        }

    }
    if (settingsOpen) DisplaySettings(preferences, testingAdhan,
        onToggleAdhanTest = { testingAdhan = !testingAdhan }, onDismiss = { settingsOpen = false }) {
        onPreferences(it)
        settingsOpen = false
    }
}

// Translucent glass tint and fixed edge reflections keep the sky visible without
// a costly full-screen backdrop blur on TV hardware.
private fun Modifier.panel(highlight: Boolean = false): Modifier = clip(RoundedCornerShape(22.dp))
    .background(Brush.linearGradient(listOf(
        (if (highlight) Color(0xFF49412F) else Color(0xFF263A48)).copy(alpha = .88f),
        Color(0xFF0E1D29).copy(alpha = .92f),
        Color(0xFF192E3C).copy(alpha = .82f))))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .10f),
        Color.Transparent, Color.White.copy(alpha = .025f))))
    .border(1.dp, Brush.linearGradient(listOf(
        Color.White.copy(alpha = if (highlight) .55f else .35f),
        Color.White.copy(alpha = .06f), Color.White.copy(alpha = .22f))), RoundedCornerShape(22.dp))

@Composable
private fun DisplaySettings(initial: DisplayPreferences, testingAdhan: Boolean,
    onToggleAdhanTest: () -> Unit, onDismiss: () -> Unit, onSave: (DisplayPreferences) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        SettingsVisibility.dialogOpen = true
        onDispose {
            SettingsVisibility.dialogOpen = false
            SettingsVisibility.reveal()
        }
    }
    var draft by remember { mutableStateOf(initial) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, onPrimary = Ink, surface = Ink, onSurface = Cream)) {
        AlertDialog(onDismissRequest = onDismiss, title = { Text("Display settings") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Marhaba ${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}", color = Gold)
                    Text(listOf(LivePlaybackDiagnostics.state.label, LivePlaybackDiagnostics.quality)
                        .filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp)
                    OutlinedButton(onClick = { LivePlaybackDiagnostics.restartRequest++ }) { Text("Reconnect live video") }
                    Text("${LivePlaybackDiagnostics.bufferSeconds}s video ready · ${LivePlaybackDiagnostics.rebuffers} buffering events · ${LivePlaybackDiagnostics.reconnects} reconnects", fontSize = 12.sp)
                    Text("${LivePlaybackDiagnostics.droppedFrames} dropped frames reported this session", fontSize = 12.sp)
                    Text(UpdateChecker.status, color = Muted, fontSize = 13.sp)
                    OutlinedButton(enabled = !UpdateChecker.busy, onClick = {
                        if (UpdateChecker.needsPermission) UpdateChecker.openInstallPermission(context)
                        else scope.launch { UpdateChecker.checkAndInstall(context) }
                    }) { Text(if (UpdateChecker.needsPermission) "Allow app updates" else "Check for update") }
                    Text("Quiet display · Adhan at prayer times", color = Gold, fontSize = 12.sp)
                    Text("Live video is silent. The scheduled adhan plays at 100% in-app volume.", color = Muted, fontSize = 12.sp)
                    OutlinedButton(onClick = onToggleAdhanTest) {
                        Text(if (testingAdhan) "Stop adhan test" else "Test adhan · Full volume")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reduce background motion", Modifier.weight(1f))
                        Switch(draft.reduceMotion, { draft = draft.copy(reduceMotion = it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Arabic prayer names", Modifier.weight(1f))
                        Switch(draft.arabic, { draft = draft.copy(arabic = it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("24-hour clock", Modifier.weight(1f))
                        Switch(draft.clock24, { draft = draft.copy(clock24 = it) })
                    }
                    Text("Cloud footage: Editor · CC BY 3.0. Looped, slowed and color blended for this display.", color = Muted, fontSize = 10.sp)
                    TextButton(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://commons.wikimedia.org/wiki/File:Clouds_(time_lapse).webm"))) }) { Text("Footage source & license", fontSize = 11.sp) }
                }
            },
            confirmButton = { TextButton(onClick = { onSave(draft) }) { Text("Save display") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    }
}

@Composable
private fun SettingsGear(focusRequester: FocusRequester, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)
        .focusRequester(focusRequester)
        .onFocusChanged { focused = it.isFocused }
        .clip(androidx.compose.foundation.shape.CircleShape)
        .background(Color.White.copy(alpha = .06f))
        .border(if (focused) 2.dp else 1.dp, if (focused) Gold else Color.White.copy(alpha = .18f),
            androidx.compose.foundation.shape.CircleShape)
        .semantics { contentDescription = "Display settings and app updates" }) {
        Canvas(Modifier.size(21.dp)) {
            val center = Offset(size.width / 2, size.height / 2)
            val r = size.width * .44f
            val gear = Path()
            for (i in 0 until 64) {
                val angle = i * 2 * Math.PI / 64 - Math.PI / 2
                val radius = r * if (i % 8 in 2..5) 1f else .78f
                val x = center.x + cos(angle).toFloat() * radius
                val y = center.y + sin(angle).toFloat() * radius
                if (i == 0) gear.moveTo(x, y) else gear.lineTo(x, y)
            }
            gear.close()
            drawPath(gear, Cream.copy(alpha = .9f), style = Stroke(1.4.dp.toPx()))
            drawCircle(Cream.copy(alpha = .9f), size.width * .14f, center, style = Stroke(1.4.dp.toPx()))
        }
    }
}
