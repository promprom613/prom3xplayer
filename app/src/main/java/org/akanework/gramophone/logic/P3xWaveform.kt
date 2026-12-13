package org.akanework.gramophone.logic

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real waveform of a song for the Waveform seek style. One low priority thread decodes the song
 * and keeps only 160 peaks. It starts late on purpose (the caller passes the delay) so the song
 * change animation never competes with it, and every new request cancels the one before.
 */
object P3xWaveform {
    const val BUCKETS = 160
    private const val STEP = 12
    private const val ABORT_MS = 60_000L
    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    @Volatile
    private var live = 0

    fun cancel() {
        pending?.let { main.removeCallbacks(it) }
        pending = null
        live++
    }

    /**
     * Nothing (not even the cache read) happens before [delayMs]; and when the player is not on
     * screen at that moment ([ready] false) the wait simply continues one second at a time.
     */
    fun request(
        context: Context, key: String, uri: Uri, delayMs: Long,
        ready: () -> Boolean = { true }, cb: (FloatArray?) -> Unit
    ) {
        cancel()
        val ticket = live
        val app = context.applicationContext
        val r = object : Runnable {
          override fun run() {
            pending = null
            if (ticket != live) return
            if (!ready()) {
                pending = this
                main.postDelayed(this, 1000L)
                return
            }
            val t = Thread({
                try {
                    // quick, but never the UI or audio threads
                    android.os.Process.setThreadPriority(5)
                } catch (_: Throwable) {
                }
                val tw = android.os.SystemClock.uptimeMillis()
                val cached = readCache(app, key)
                val w = cached ?: decode(app, uri, ticket)?.also {
                    if (ticket == live) writeCache(app, key, it)
                }
                P3xPerf.mark(
                    if (cached != null) "wave_cache" else "wave_decoded",
                    "${android.os.SystemClock.uptimeMillis() - tw} ms ok=${w != null}"
                )
                if (w != null && ticket == live) {
                    main.post { if (ticket == live) cb(w) }
                }
            }, "p3x-wave")
            t.isDaemon = true
            t.start()
          }
        }
        pending = r
        main.postDelayed(r, delayMs)
    }

    /** Decodes a song ahead of time (the next one) just to fill the cache. */
    fun prefetch(context: Context, key: String, uri: Uri, delayMs: Long) {
        val ticket = live
        val app = context.applicationContext
        main.postDelayed({
            if (ticket != live) return@postDelayed
            val t = Thread({
                try {
                    android.os.Process.setThreadPriority(10)
                } catch (_: Throwable) {
                }
                if (readCache(app, key) == null) {
                    decode(app, uri, ticket)?.let { if (ticket == live) writeCache(app, key, it) }
                }
            }, "p3x-wave-next")
            t.isDaemon = true
            t.start()
        }, delayMs)
    }

    private fun cacheFile(ctx: Context, key: String): File {
        val md = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        val name = md.joinToString("") { "%02x".format(it) }
        return File(File(ctx.cacheDir, "p3x_wave2"), name)
    }

    private fun readCache(ctx: Context, key: String): FloatArray? = try {
        val f = cacheFile(ctx, key)
        if (f.length() == BUCKETS.toLong()) {
            val b = f.readBytes()
            FloatArray(BUCKETS) { (b[it].toInt() and 0xFF) / 255f }
        } else null
    } catch (_: Throwable) {
        null
    }

    private fun writeCache(ctx: Context, key: String, w: FloatArray) {
        try {
            val f = cacheFile(ctx, key)
            f.parentFile?.mkdirs()
            f.writeBytes(ByteArray(BUCKETS) { (w[it].coerceIn(0f, 1f) * 255f).toInt().toByte() })
        } catch (_: Throwable) {
        }
    }

    private fun decode(ctx: Context, uri: Uri, ticket: Int): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    fmt = f
                    break
                }
            }
            if (track < 0 || fmt == null) return null
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION))
                fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            if (durUs <= 0L) return null
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            ex.selectTrack(track)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(fmt, null, null, 0)
            codec.start()
            val sumSq = FloatArray(BUCKETS)
            val cnt = IntArray(BUCKETS)
            val info = MediaCodec.BufferInfo()
            val t0 = SystemClock.uptimeMillis()
            var inDone = false
            var outDone = false
            var isFloat = false
            val cd: MediaCodec = codec
            // fast path: decode only a ~240 ms window at the middle of each of the 160 buckets
            // (seek + short decode) instead of the whole song; falls back to the full decode
            fun sparse(): Boolean {
                val sinfo = MediaCodec.BufferInfo()
                val windowUs = 240_000L
                val preUs = 50_000L
                val t1 = SystemClock.uptimeMillis()
                for (bk in 0 until BUCKETS) {
                    if (ticket != live || SystemClock.uptimeMillis() - t1 > 20_000L) return false
                    val target = ((bk * 2L + 1L) * durUs) / (BUCKETS * 2L) - windowUs / 2L
                    ex.seekTo(target.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    cd.flush()
                    var sDone = false
                    var guard = 0
                    while (guard++ < 300) {
                        var fed = 0
                        while (!sDone && fed < 4) {
                            val i = cd.dequeueInputBuffer(0L)
                            if (i < 0) break
                            val st = ex.sampleTime
                            val buf = cd.getInputBuffer(i)
                            val n = if (st < 0L || st > target + windowUs || buf == null) -1
                            else ex.readSampleData(buf, 0)
                            if (n < 0) {
                                cd.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sDone = true
                            } else {
                                cd.queueInputBuffer(i, 0, n, st, 0)
                                ex.advance()
                            }
                            fed++
                        }
                        val o = cd.dequeueOutputBuffer(sinfo, 3000L)
                        if (o >= 0) {
                            val pts = sinfo.presentationTimeUs
                            if (sinfo.size > 0 && pts >= target + preUs) {
                                val ob = cd.getOutputBuffer(o)
                                if (ob != null) {
                                    ob.position(sinfo.offset)
                                    ob.limit(sinfo.offset + sinfo.size)
                                    ob.order(ByteOrder.nativeOrder())
                                    val b = ((pts * BUCKETS) / durUs).toInt().coerceIn(0, BUCKETS - 1)
                                    var s = 0f
                                    var c = 0
                                    if (isFloat) {
                                        val fb = ob.asFloatBuffer()
                                        var k = 0
                                        while (k < fb.limit()) {
                                            val v = fb.get(k)
                                            s += v * v
                                            c++
                                            k += 4
                                        }
                                    } else {
                                        val sb = ob.asShortBuffer()
                                        var k = 0
                                        while (k < sb.limit()) {
                                            val v = sb.get(k).toInt() / 32768f
                                            s += v * v
                                            c++
                                            k += 4
                                        }
                                    }
                                    sumSq[b] += s
                                    cnt[b] += c
                                }
                            }
                            cd.releaseOutputBuffer(o, false)
                            if (sinfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 ||
                                pts >= target + windowUs
                            ) break
                        } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val of = cd.outputFormat
                            isFloat = Build.VERSION.SDK_INT >= 24 &&
                                of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        }
                    }
                }
                var have = 0
                for (c in cnt) if (c > 0) have++
                return have >= BUCKETS * 7 / 10
            }

            val sparseOk = try {
                sparse()
            } catch (_: Throwable) {
                false
            }
            if (!sparseOk) {
                java.util.Arrays.fill(sumSq, 0f)
                java.util.Arrays.fill(cnt, 0)
                try {
                    ex.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    cd.flush()
                } catch (_: Throwable) {
                }
            while (!outDone) {
                if (ticket != live || SystemClock.uptimeMillis() - t0 > ABORT_MS) return null
                var fed = 0
                while (!inDone && fed < 8) {
                    val i = codec.dequeueInputBuffer(if (fed == 0) 2000L else 0L)
                    if (i < 0) break
                    val buf = codec.getInputBuffer(i)
                    val n = if (buf != null) ex.readSampleData(buf, 0) else -1
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inDone = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                        ex.advance()
                    }
                    fed++
                }
                val o = codec.dequeueOutputBuffer(info, if (inDone) 5000L else 1000L)
                if (o >= 0) {
                    if (info.size > 0) {
                        val ob = codec.getOutputBuffer(o)
                        if (ob != null) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            ob.order(ByteOrder.nativeOrder())
                            val b = ((info.presentationTimeUs * BUCKETS) / durUs).toInt()
                                .coerceIn(0, BUCKETS - 1)
                            var s = 0f
                            var c = 0
                            if (isFloat) {
                                val fb = ob.asFloatBuffer()
                                var k = 0
                                while (k < fb.limit()) {
                                    val v = fb.get(k)
                                    s += v * v
                                    c++
                                    k += STEP
                                }
                            } else {
                                val sb = ob.asShortBuffer()
                                var k = 0
                                while (k < sb.limit()) {
                                    val v = sb.get(k).toInt() / 32768f
                                    s += v * v
                                    c++
                                    k += STEP
                                }
                            }
                            sumSq[b] += s
                            cnt[b] += c
                        }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    isFloat = Build.VERSION.SDK_INT >= 24 &&
                        of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                }
            }
            }
            // loudness (RMS) per bucket: peaks of a loud master are all ~1.0 and look flat
            val peaks = FloatArray(BUCKETS) { if (cnt[it] > 0) sqrt(sumSq[it] / cnt[it]) else 0f }
            var any = false
            for (v in peaks) if (v > 0f) any = true
            if (!any) return null
            // fill empty buckets from the left neighbour (and the first ones from the right)
            for (i in 1 until BUCKETS) if (peaks[i] <= 0f) peaks[i] = peaks[i - 1]
            for (i in BUCKETS - 2 downTo 0) if (peaks[i] <= 0f) peaks[i] = peaks[i + 1]
            val soft = FloatArray(BUCKETS)
            for (i in 0 until BUCKETS) {
                val a = peaks[(i - 1).coerceAtLeast(0)]
                val c = peaks[(i + 1).coerceAtMost(BUCKETS - 1)]
                soft[i] = (a + 2f * peaks[i] + c) / 4f
            }
            // normalise by percentiles so every song uses the full range, then add contrast
            val sorted = soft.sortedArray()
            val hi = sorted[(BUCKETS * 0.95f).toInt().coerceIn(0, BUCKETS - 1)]
            val lo = sorted[(BUCKETS * 0.08f).toInt().coerceIn(0, BUCKETS - 1)] * 0.7f
            if (hi <= lo + 1e-6f) return FloatArray(BUCKETS) { 0.5f }
            val out = FloatArray(BUCKETS) {
                ((soft[it] - lo) / (hi - lo)).coerceIn(0f, 1f).pow(1.3f)
            }
            return out
        } catch (_: Throwable) {
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                ex.release()
            } catch (_: Throwable) {
            }
        }
    }
}
