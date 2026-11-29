package com.mpls.salattv

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

internal enum class StreamState(val label: String) {
    CONNECTING("Connecting to Makkah"),
    LIVE("Live"),
    BUFFERING("Buffering live video"),
    RECONNECTING("Reconnecting to Makkah")
}

internal fun playbackStalled(attemptMs: Long, frameAgeMs: Long?, buffering: Boolean): Boolean =
    when {
        frameAgeMs == null -> attemptMs >= 18_000
        buffering -> frameAgeMs >= 15_000
        else -> frameAgeMs >= 7_000
    }

@OptIn(UnstableApi::class)
internal fun createMakkahPlayer(context: Context): ExoPlayer {
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent(OfficialMakkahStream.USER_AGENT)
        .setDefaultRequestProperties(mapOf("Referer" to OfficialMakkahStream.PAGE,
            "Origin" to "https://aloula.sba.sa", "Cache-Control" to "no-cache"))
        .setConnectTimeoutMs(7_000)
        .setReadTimeoutMs(7_000)
    return ExoPlayer.Builder(context)
        .setLoadControl(DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 35_000, 2_000, 4_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build())
        .setMediaSourceFactory(DefaultMediaSourceFactory(http))
        .build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setMaxVideoSize(1920, 1080)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .build()
        }
}

/** One recovery loop for the foreground session. Each official retry resolves a fresh URL. */
@OptIn(UnstableApi::class)
internal suspend fun playMakkah(player: ExoPlayer) {
    val diagnostics = LivePlaybackDiagnostics
    val latestFrameAt = AtomicLong(0)
    val frameListener = VideoFrameMetadataListener { _, _, _, _ ->
        latestFrameAt.set(SystemClock.elapsedRealtime())
    }
    val analytics = object : AnalyticsListener {
        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long
        ) {
            diagnostics.droppedFrames += droppedFrames
        }
    }
    player.setVideoFrameMetadataListener(frameListener)
    player.addAnalyticsListener(analytics)
    diagnostics.droppedFrames = 0
    diagnostics.rebuffers = 0
    diagnostics.reconnects = 0
    try {
        var official = true
        var failedAttempts = 0
        while (true) {
            diagnostics.state = if (failedAttempts == 0) StreamState.CONNECTING else StreamState.RECONNECTING
            diagnostics.quality = ""
            diagnostics.bufferSeconds = 0
            val url = if (official) withTimeoutOrNull(7_000) { OfficialMakkahStream.resolve() } else
                "https://cdn-globecast.akamaized.net/live/eds/saudi_quran/hls_roku/index.m3u8"
            if (url != null) {
                val start = SystemClock.elapsedRealtime()
                latestFrameAt.set(0)
                player.setMediaItem(MediaItem.Builder()
                    .setUri(url)
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder()
                        .setTargetOffsetMs(if (official) 16_000 else 25_000)
                        .setMinPlaybackSpeed(1f)
                        .setMaxPlaybackSpeed(1f)
                        .build())
                    .build())
                player.prepare()
                player.play()

                var previousState = diagnostics.state
                var previousFormat: androidx.media3.common.Format? = null
                while (true) {
                    delay(500)
                    val now = SystemClock.elapsedRealtime()
                    val frameAt = latestFrameAt.get().takeIf { it >= start }
                    val buffering = player.playbackState == Player.STATE_BUFFERING
                    if (player.playerError != null || player.playbackState == Player.STATE_ENDED ||
                        playbackStalled(now - start, frameAt?.let { now - it }, buffering)) break

                    val state = when {
                        frameAt == null -> previousState
                        buffering -> StreamState.BUFFERING
                        now - frameAt < 1_500 -> StreamState.LIVE
                        else -> StreamState.RECONNECTING
                    }
                    if (state == StreamState.BUFFERING && previousState != state) diagnostics.rebuffers++
                    diagnostics.state = state
                    previousState = state
                    if (state == StreamState.LIVE && now - start >= 20_000) failedAttempts = 0
                    diagnostics.bufferSeconds = (player.totalBufferedDuration / 1000).toInt()
                    val format = player.videoFormat
                    if (format != previousFormat) {
                        diagnostics.quality = format?.takeIf { it.height > 0 }?.let {
                            "${it.height}p" + if (it.frameRate > 0) " · ${"%.0f".format(Locale.US, it.frameRate)} fps" else ""
                        }.orEmpty()
                        previousFormat = format
                    }
                }
                player.stop()
                diagnostics.reconnects++
            }
            failedAttempts++
            official = !official
            diagnostics.state = StreamState.RECONNECTING
            if (failedAttempts >= 2) delay((failedAttempts * 1_000L).coerceAtMost(10_000L))
        }
    } finally {
        player.clearVideoFrameMetadataListener(frameListener)
        player.removeAnalyticsListener(analytics)
        player.stop()
        player.clearMediaItems()
        diagnostics.state = StreamState.CONNECTING
    }
}
