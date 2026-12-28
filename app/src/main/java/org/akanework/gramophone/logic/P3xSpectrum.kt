package org.akanework.gramophone.logic

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Passes audio through untouched and notes how loud each frequency band is, stamped with the
 * song position. The sound is processed before it is heard, so readers ask by position.
 */
class P3xSpectrum : BaseAudioProcessor() {
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }
    private val twCos = FloatArray(N / 2) { cos(-2 * PI * it / N).toFloat() }
    private val twSin = FloatArray(N / 2) { sin(-2 * PI * it / N).toFloat() }
    private var filled = 0
    private val scratch = ByteArray(BANDS)
    private var frames = 0L
    private var offsetUs = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT ->
                inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    private fun sample(b: ByteBuffer, i: Int): Float = when (inputAudioFormat.encoding) {
        C.ENCODING_PCM_16BIT -> b.getShort(i) / 32768f
        C.ENCODING_PCM_24BIT -> ((b.get(i).toInt() and 0xFF) or
            ((b.get(i + 1).toInt() and 0xFF) shl 8) or (b.get(i + 2).toInt() shl 16)) / 8388608f
        C.ENCODING_PCM_32BIT -> b.getInt(i) / 2147483648f
        else -> b.getFloat(i)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        var p = inputBuffer.position()
        val end = inputBuffer.limit()
        if (p >= end) return
        val frame = inputAudioFormat.bytesPerFrame
        val channels = inputAudioFormat.channelCount
        val width = frame / channels
        // screen off or app hidden: nobody sees bars, skip the math and only keep the clock
        if (!visible) {
            frames += (end - p) / frame
            filled = 0
            p = end
        }
        while (p + frame <= end) {
            var mix = 0f
            for (ch in 0 until channels) mix += sample(inputBuffer, p + ch * width)
            re[filled] = mix / channels * window[filled]
            filled++
            frames++
            if (filled == N) {
                analyse()
                filled = 0
            }
            p += frame
        }
        replaceOutputBuffer(end - inputBuffer.position()).put(inputBuffer).flip()
    }

    private fun analyse() {
        im.fill(0f)
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val t = re[i]
                re[i] = re[j]
                re[j] = t
            }
        }
        var len = 2
        while (len <= N) {
            val step = N / len
            var i = 0
            while (i < N) {
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val wr = twCos[k * step]
                    val wi = twSin[k * step]
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                i += len
            }
            len *= 2
        }
        val rate = inputAudioFormat.sampleRate
        val bands = scratch
        var lo = 50f
        val ratio = (14000f / 50f).pow(1f / BANDS)
        for (n in 0 until BANDS) {
            val hi = lo * ratio
            val from = (lo * N / rate).toInt().coerceIn(1, N / 2 - 1)
            val to = (hi * N / rate).toInt().coerceIn(from, N / 2 - 1)
            var peak = 0f
            for (k in from..to) peak = maxOf(peak, re[k] * re[k] + im[k] * im[k])
            // highs carry less energy than bass: lift them 3 dB per octave above 200 Hz
            val tilt = if (lo > 200f) 3f * (log10(lo / 200f) / 0.30103f) else 0f
            val db = 20f * log10(sqrt(peak) / (N / 4f) + 1e-6f) + tilt
            bands[n] = (((db + 54f) / 48f).coerceIn(0f, 1f) * 127f).toInt().toByte()
            lo = hi
        }
        store((offsetUs + frames * 1_000_000L / rate) / 1000L, bands)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        offsetUs = streamMetadata.positionOffsetUs
        frames = 0L
        filled = 0
    }

    companion object {
        private const val N = 1024
        const val BANDS = 32
        private const val SIZE = 1024
        private val times = LongArray(SIZE) { -1L }
        private val data = Array(SIZE) { ByteArray(BANDS) }
        private var head = 0

        @Volatile
        var visible = true

        @Volatile
        var playing: (() -> Boolean)? = null

        /** set by the activity: where the song is right now, in ms */
        @Volatile
        var position: (() -> Long?)? = null

        @Synchronized
        private fun store(ms: Long, bands: ByteArray) {
            times[head] = ms
            bands.copyInto(data[head])
            head = (head + 1) % SIZE
        }

        /** Levels 0..1 of what is audible now; false when nothing matches. Newest first. */
        @Synchronized
        fun levels(out: FloatArray): Boolean {
            val now = position?.invoke() ?: return false
            for (back in 1..SIZE) {
                val i = (head - back + SIZE) % SIZE
                val t = times[i]
                if (t >= 0 && t <= now && now - t < 150L) {
                    val bands = data[i]
                    for (n in out.indices) out[n] = bands[n] / 127f
                    return true
                }
            }
            return false
        }
    }
}
