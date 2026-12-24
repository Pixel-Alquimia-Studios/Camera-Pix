package com.mooncamera.app.camera

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun rememberAudioVuLevel(enabled: Boolean): Float {
    val context = LocalContext.current
    var level by remember { mutableFloatStateOf(0f) }

    DisposableEffect(enabled) {
        if (!enabled || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            level = 0f
            onDispose { }
        } else {
            var recorder: AudioRecord? = null
            var job: Job? = null
            try {
                val sampleRate = 16000
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(1024)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                    recorder.startRecording()
                    val buf = ShortArray(minBuf / 2)
                    job = CoroutineScope(Dispatchers.IO).launch {
                        while (isActive) {
                            val read = recorder.read(buf, 0, buf.size)
                            if (read > 0) {
                                var peak = 0
                                for (i in 0 until read) {
                                    val v = abs(buf[i].toInt())
                                    if (v > peak) peak = v
                                }
                                val norm = (peak / 24000f).coerceIn(0f, 1f)
                                level = level * 0.5f + norm * 0.5f
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                level = 0f
            }

            onDispose {
                job?.cancel()
                runCatching {
                    recorder?.stop()
                    recorder?.release()
                }
            }
        }
    }

    return level
}
