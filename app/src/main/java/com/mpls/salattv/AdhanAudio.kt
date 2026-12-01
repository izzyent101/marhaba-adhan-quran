package com.mpls.salattv

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Keep a local copy so source media stays available after unplugging the USB drive. */
internal object AdhanAudio {
    fun customFile(context: Context): File = File(context.filesDir, "adhan.custom")
    fun playbackUri(context: Context): Uri {
        val custom = customFile(context)
        return if (custom.isFile) Uri.fromFile(custom)
        else Uri.parse("android.resource://${context.packageName}/${R.raw.adhan_cairo}")
    }

    suspend fun import(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val temporary = File.createTempFile("adhan-", ".audio", context.filesDir)
        try {
            val input = checkNotNull(context.contentResolver.openInputStream(uri)) { "Couldn’t open the audio file." }
            input.use { stream ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var bytesCopied = 0L
                    while (true) {
                        ensureActive()
                        val count = stream.read(buffer)
                        if (count == -1) break
                        bytesCopied += count
                        check(bytesCopied <= 64L * 1024L * 1024L) { "Choose an audio file under 64 MB." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(temporary.absolutePath)
                val audioTrack = (0 until extractor.trackCount).any {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
                check(audioTrack) { "Choose a WAV, FLAC, AAC or MP3 recording." }
            } finally {
                extractor.release()
            }
            ensureActive()
            check(temporary.renameTo(customFile(context))) { "Couldn’t save the audio file." }
        } finally {
            temporary.delete()
        }
    }
}
