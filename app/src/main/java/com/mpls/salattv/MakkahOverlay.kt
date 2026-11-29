package com.mpls.salattv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MakkahOverlay(modifier: Modifier) {
    val state = LivePlaybackDiagnostics.state
    Box(modifier) {
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6040D16))))
            .padding(start = 18.dp, end = 18.dp, top = 34.dp, bottom = 15.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("مَكَّة الْمُكَرَّمَة", color = Color(0xFFE6C784), fontSize = 12.sp, maxLines = 1)
                Text("Masjid al-Haram", color = Color(0xFFF5F0E5), fontFamily = FontFamily.Serif,
                    fontSize = 24.sp, maxLines = 1)
            }
            val quality = LivePlaybackDiagnostics.quality.substringBefore(" · ")
            val statusShape = RoundedCornerShape(50)
            Row(Modifier.clip(statusShape).background(Color(0xB5101D28))
                .border(1.dp, Color.White.copy(alpha = .22f), statusShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val live = state == StreamState.LIVE
                Box(Modifier.size(6.dp).clip(CircleShape)
                    .background(if (live) Color(0xFF74D9AE) else Color(0xFFE6C784)))
                val label = when (state) {
                    StreamState.LIVE -> if (quality.isEmpty()) "LIVE" else "LIVE · $quality"
                    StreamState.CONNECTING -> "CONNECTING"
                    StreamState.BUFFERING -> "BUFFERING"
                    StreamState.RECONNECTING -> "RECONNECTING"
                }
                Text(label, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Medium, letterSpacing = .6.sp)
            }
        }
    }
}
