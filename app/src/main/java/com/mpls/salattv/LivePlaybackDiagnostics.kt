package com.mpls.salattv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

internal object LivePlaybackDiagnostics {
    var quality by mutableStateOf("")
    var state by mutableStateOf(StreamState.CONNECTING)
    var rebuffers by mutableIntStateOf(0)
    var bufferSeconds by mutableIntStateOf(0)
    var reconnects by mutableIntStateOf(0)
    var restartRequest by mutableIntStateOf(0)
    var droppedFrames by mutableIntStateOf(0)
}
