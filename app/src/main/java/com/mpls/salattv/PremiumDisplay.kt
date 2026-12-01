package com.mpls.salattv

import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    scheduledAdhan: AdhanRecording?,
    preferences: DisplayPreferences, onPreferences: (DisplayPreferences) -> Unit
) {
    var settingsOpen by remember { mutableStateOf(false) }
    var testingAdhan by remember { mutableStateOf<AdhanRecording?>(null) }
    val isPrayerWindow = scheduledAdhan != null
    LaunchedEffect(scheduledAdhan) {
        if (scheduledAdhan != null) testingAdhan = null
    }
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
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val prayers = listOf("Fajr" to "الفجر", "Dhuhr" to "الظهر", "Asr" to "العصر",
        "Maghrib" to "المغرب", "Isha" to "العشاء")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(54.dp)) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WeatherIcon(weather?.kind ?: WeatherKind.CLOUD, weather?.isDay ?: true, Modifier.size(29.dp))
                Column {
                    Text(weather?.let { "${it.tempF}°F  ·  ${it.condition}" } ?: "Minneapolis weather",
                        color = Cream, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sunLabel = if (sunSetting) "Sunset" else "Sunrise"
                    val sunTime = formatDisplayTime(timings[if (sunSetting) "Maghrib" else "Sunrise"], preferences.clock24)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sunLabel, color = Gold, fontSize = 10.sp, maxLines = 1)
                        SegmentedTime(sunTime, height = 12.dp, active = Gold)
                    }
                }
            }
            Box(Modifier.align(Alignment.Center).width(220.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val center = Offset(size.width / 2, size.height / 2)
                    val radius = size.height * .49f
                    withTransform({ scale(size.width / size.height, 1f, center) }) {
                        drawCircle(Brush.radialGradient(listOf(
                            Gold.copy(alpha = .23f), Gold.copy(alpha = .08f), Color.Transparent),
                            center = center, radius = radius), radius = radius, center = center)
                    }
                }
                Image(painterResource(R.drawable.marhaba_logo), "Marhaba Grill",
                    Modifier.width(130.dp).fillMaxHeight(), contentScale = ContentScale.Fit)
            }
            if (controlsVisible) {
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (UpdateChecker.updateReady) Text("Update ready", color = Gold, fontSize = 11.sp)
                    SettingsGear(gearFocus, onClick = { settingsOpen = true })
                }
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(15.dp)) {
            Box(Modifier.weight(.66f).fillMaxHeight()) {
                StreamView(scheduledAdhan, testingAdhan, onAdhanTestFinished = { testingAdhan = null })
            }
            Column(Modifier.weight(.34f).fillMaxHeight().panel()
                .padding(horizontal = 19.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                    Text("MINNEAPOLIS LOCAL TIME", color = Gold, fontSize = 9.sp, letterSpacing = 1.6.sp, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    DigitalClock(now, preferences.clock24)
                    Spacer(Modifier.height(5.dp))
                    CalendarDates(now, data)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha = .27f)))
                Column(Modifier.weight(.78f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                    Text(if (isPrayerWindow) "TIME FOR PRAYER" else "NEXT PRAYER", color = Gold,
                        fontSize = 9.sp, letterSpacing = 1.6.sp, maxLines = 1)
                    Text(if (isPrayerWindow) "Prayer time" else next?.name ?: "Prayer times",
                        color = Cream, fontSize = 31.sp, lineHeight = 35.sp, fontFamily = FontFamily.Serif,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (next != null && !isPrayerWindow) {
                        val remainingMinutes = (next.diffMs + 59_999) / 60_000
                        val countdown = when {
                            remainingMinutes <= 1 -> "In 1 min"
                            remainingMinutes < 60 -> "In $remainingMinutes min"
                            else -> "In ${remainingMinutes / 60}h ${remainingMinutes % 60}m"
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            SegmentedTime(formatDisplayTime(timings[next.name], preferences.clock24), height = 18.dp, active = Gold)
                            Text(countdown, color = Muted, fontSize = 11.sp, maxLines = 1)
                        }
                    } else {
                        val detail = when {
                            isPrayerWindow -> "حان وقت الصلاة"
                            scheduleUnavailable -> "Temporarily unavailable"
                            else -> "Loading schedule…"
                        }
                        Text(detail, color = Muted, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().panel().padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Today’s Prayer Times", color = Cream, fontFamily = FontFamily.Serif, fontSize = 17.sp, maxLines = 1)
                Text("for Minneapolis, MN 55408", color = Muted, fontSize = 11.sp, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                prayers.forEach { (name, arabicName) ->
                    val selected = !isPrayerWindow && next?.name == name
                    val shape = RoundedCornerShape(10.dp)
                    Column(Modifier.weight(1f).height(56.dp).clip(shape)
                        .background(if (selected) Color(0xFF67552E) else Color.White.copy(alpha = .045f))
                        .border(1.dp, Gold.copy(alpha = if (selected) .5f else .12f), shape)
                        .padding(horizontal = 9.dp, vertical = 5.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = if (selected) Gold else Cream, fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                            if (preferences.arabic) Text(arabicName, color = if (selected) Cream else Muted,
                                fontSize = 11.sp, maxLines = 1)
                        }
                        SegmentedTime(formatDisplayTime(timings[name], preferences.clock24),
                            height = 20.dp, active = if (selected) Gold else Cream)
                    }
                }
            }
        }
    }
    if (settingsOpen) DisplaySettings(preferences, testingAdhan, isPrayerWindow,
        onToggleAdhanTest = { recording -> testingAdhan = recording.takeUnless { it == testingAdhan } },
        onUpdate = { scope.launch { UpdateChecker.updateAction(context) } }, onDismiss = { settingsOpen = false }) {
        onPreferences(it)
        settingsOpen = false
    }
}

@Composable
private fun CalendarDates(now: Date, data: PrayerData?) {
    fun date(pattern: String, locale: Locale) = SimpleDateFormat(pattern, locale).apply {
        timeZone = TimeZone.getTimeZone("America/Chicago")
    }.format(now)
    val arabic = Locale.forLanguageTag("ar")
    Text(date("EEE, MMMM d, yyyy", Locale.US), color = Cream, fontSize = 12.sp, maxLines = 1)
    Text(date("EEEE، d MMMM yyyy", arabic), color = Muted, fontSize = 12.sp, maxLines = 1)
    if (data != null) {
        val arabicNumbers = java.text.NumberFormat.getIntegerInstance(arabic).apply { isGroupingUsed = false }
        val year = data.hijriYear.toIntOrNull()?.let { arabicNumbers.format(it) }.orEmpty()
        Text("${data.hijriDay} ${data.hijriMonthEn} ${data.hijriYear}",
            color = Gold, fontSize = 10.sp, maxLines = 1)
        Text("${arabicNumbers.format(data.hijriDay)} ${data.hijriMonthAr} $year هـ",
            color = Gold, fontSize = 11.sp, maxLines = 1)
    }
}

// Translucent glass tint and fixed edge reflections keep the sky visible without
// a costly full-screen backdrop blur on TV hardware.
private fun Modifier.panel(): Modifier = clip(RoundedCornerShape(22.dp))
    .background(Brush.linearGradient(listOf(
        Color(0xFF263B47).copy(alpha = .88f),
        Color(0xFF0E1D29).copy(alpha = .92f),
        Color(0xFF192E3C).copy(alpha = .82f))))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .10f),
        Color.Transparent, Color.White.copy(alpha = .025f))))
    .border(1.dp, Brush.linearGradient(listOf(
        Color.White.copy(alpha = .35f),
        Color.White.copy(alpha = .06f), Color.White.copy(alpha = .22f))), RoundedCornerShape(22.dp))

@Composable
private fun DisplaySettings(initial: DisplayPreferences, testingAdhan: AdhanRecording?, isPrayerWindow: Boolean,
    onToggleAdhanTest: (AdhanRecording) -> Unit, onUpdate: () -> Unit, onDismiss: () -> Unit, onSave: (DisplayPreferences) -> Unit) {
    val context = LocalContext.current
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
                    Text(UpdateChecker.status, color = Muted, fontSize = 13.sp)
                    OutlinedButton(enabled = UpdateChecker.canAct, onClick = onUpdate) {
                        Text(UpdateChecker.buttonLabel)
                    }
                    Text(listOf(LivePlaybackDiagnostics.state.label, LivePlaybackDiagnostics.quality)
                        .filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp)
                    OutlinedButton(onClick = { LivePlaybackDiagnostics.restartRequest++ }) { Text("Reconnect live video") }
                    Text("Buffer ${LivePlaybackDiagnostics.bufferSeconds}s · Interruptions ${LivePlaybackDiagnostics.rebuffers} · Reconnects ${LivePlaybackDiagnostics.reconnects}",
                        fontSize = 12.sp)
                    Text("Dropped frames ${LivePlaybackDiagnostics.droppedFrames}", fontSize = 12.sp)
                    Text("Adhan recordings", color = Gold)
                    Text("Saved on this TV for offline playback at prayer times.", color = Muted, fontSize = 12.sp)
                    AdhanRecording.entries.forEach { recording ->
                        AdhanRecordingSettings(recording, testingAdhan, isPrayerWindow, onToggleAdhanTest)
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
private fun AdhanRecordingSettings(
    recording: AdhanRecording,
    testingAdhan: AdhanRecording?,
    isPrayerWindow: Boolean,
    onToggleAdhanTest: (AdhanRecording) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedRecording = remember(context, recording) { AdhanAudio.customFile(context, recording) }
    var installed by remember(savedRecording) { mutableStateOf(savedRecording.isFile) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val pickAdhan = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            saving = true
            try {
                AdhanAudio.import(context, recording, uri)
                installed = true
                status = "Recording saved on this TV."
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                status = error.message ?: "Couldn’t import audio."
            } finally {
                saving = false
            }
        }
    }

    val isTesting = testingAdhan == recording
    val canEdit = testingAdhan == null && !isPrayerWindow && !saving
    val source = when {
        installed -> "Your recording"
        recording == AdhanRecording.FAJR -> "Uses the standard adhan until a Fajr recording is selected"
        else -> "Cairo field recording"
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(recording.label, color = Cream, fontSize = 14.sp)
        Text(source, color = Muted, fontSize = 12.sp)
        OutlinedButton(enabled = canEdit || (isTesting && !isPrayerWindow), onClick = { onToggleAdhanTest(recording) }) {
            Text(if (isTesting) "Stop test" else "Test ${recording.label}")
        }
        OutlinedButton(enabled = canEdit, onClick = {
            try { pickAdhan.launch(arrayOf("audio/*")) }
            catch (_: android.content.ActivityNotFoundException) { status = "This TV has no audio file picker." }
        }) { Text(if (saving) "Saving recording…" else "Choose ${recording.label}") }
        if (installed) {
            TextButton(enabled = canEdit, onClick = {
                if (savedRecording.delete()) {
                    installed = false
                    status = "Recording removed."
                } else {
                    status = "Couldn’t remove the recording."
                }
            }) { Text("Remove recording") }
        }
        status?.let { Text(it, color = Muted, fontSize = 12.sp) }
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
