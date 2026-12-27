package org.akanework.gramophone.logic

import android.content.Context
import android.view.Menu
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.preference.PreferenceManager
import java.nio.ByteBuffer
import kotlin.math.abs

/** Drops only dead (digital) silence that lasts longer than 0.3 s. Quiet music stays. */
class P3xSkipSilence : BaseAudioProcessor() {
    var skippedFrames = 0L
        private set
    private var run = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT ->
                inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    // about -72 dB
    private fun quiet(b: ByteBuffer, from: Int, size: Int): Boolean {
        var i = from
        val end = from + size
        val encoding = inputAudioFormat.encoding
        while (i < end) {
            when (encoding) {
                C.ENCODING_PCM_16BIT -> { if (abs(b.getShort(i).toInt()) > 8) return false; i += 2 }
                C.ENCODING_PCM_24BIT -> {
                    // little endian, the top byte carries the sign
                    val v = (b.get(i).toInt() and 0xFF) or ((b.get(i + 1).toInt() and 0xFF) shl 8) or
                        (b.get(i + 2).toInt() shl 16)
                    if (abs(v) > 2048) return false
                    i += 3
                }
                C.ENCODING_PCM_32BIT -> { if (abs(b.getInt(i).toLong()) > 524_288L) return false; i += 4 }
                else -> { if (abs(b.getFloat(i)) > 0.00025f) return false; i += 4 }
            }
        }
        return true
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        var p = inputBuffer.position()
        val end = inputBuffer.limit()
        if (p >= end) return
        val out = replaceOutputBuffer(end - p)
        if (!on) {
            run = 0L
            out.put(inputBuffer)
        } else {
            val frame = inputAudioFormat.bytesPerFrame
            val keep = inputAudioFormat.sampleRate * 3L / 10
            while (p + frame <= end) {
                if (quiet(inputBuffer, p, frame)) run++ else run = 0L
                if (run <= keep) for (i in 0 until frame) out.put(inputBuffer.get(p + i))
                else skippedFrames++
                p += frame
            }
            inputBuffer.position(end)
        }
        out.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        skippedFrames = 0L
        run = 0L
    }

    override fun onReset() {
        skippedFrames = 0L
        run = 0L
    }

    companion object {
        const val KEY = "p3x_skip_silence"

        @Volatile
        var on = false

        fun addTo(c: Context, menu: Menu) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(c)
            val now = prefs.getBoolean(KEY, false)
            menu.add(if (now) "Skip silence: On" else "Skip silence: Off").setOnMenuItemClickListener {
                on = !now
                prefs.edit().putBoolean(KEY, !now).apply()
                true
            }
        }
    }
}
