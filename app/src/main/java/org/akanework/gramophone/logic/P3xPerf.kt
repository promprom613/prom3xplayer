package org.akanework.gramophone.logic

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Printer
import android.view.FrameMetrics
import android.view.Window
import android.widget.Toast
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.PreferenceManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Performance logger. Switch on in Settings > Optimization, use the app, switch off (or leave the
 * app): a text report lands in Downloads. It records every frame of the app window (all stages,
 * GPU time), slow main-thread messages, memory, thermal state, and named events from the player
 * and the queue, then prints percentiles, a per-phase table, a per-second timeline, the worst
 * frames with the events around them, and an automatic verdict.
 */
object P3xPerf {
    private const val KEY = "p3x_perf_log"
    private const val MAX_FRAMES = 120_000
    private const val MAX_EVENTS = 6_000

    @Volatile
    var enabled = false
        private set

    private var act: java.lang.ref.WeakReference<Activity>? = null
    private var prefs: SharedPreferences? = null
    private var thread: HandlerThread? = null
    private var listener: Any? = null
    private var sessionUri: Uri? = null
    private var sessionFile: File? = null
    private var sessionName = ""
    private var t0 = 0L
    private var wall0 = 0L

    // ---- frames (parallel arrays, tenths of a millisecond)
    private var n = 0
    private var fT = IntArray(4096) // when (ms since start)
    private var fTotal = IntArray(4096)
    private var fInput = IntArray(4096)
    private var fAnim = IntArray(4096)
    private var fLayout = IntArray(4096)
    private var fDraw = IntArray(4096)
    private var fSync = IntArray(4096)
    private var fIssue = IntArray(4096)
    private var fSwap = IntArray(4096)
    private var fGpu = IntArray(4096)
    private var fDelay = IntArray(4096)
    private var fDeadline = IntArray(4096)
    private var fPhase = IntArray(4096)
    private var fFirst = BooleanArray(4096)
    private var full = false

    // ---- phases and events
    private val phaseNames = ArrayList<String>()
    private var basePhase = "idle"
    private var timedPhase = ""
    private var timedUntil = 0L

    private class Ev(val t: Long, val name: String, val detail: String)

    private val events = ArrayList<Ev>()

    // ---- main thread slow messages
    private class Slow(val t: Long, val ms: Long, val what: String)

    private val slow = ArrayList<Slow>()
    private var slowCount = 0
    private var msgStart = 0L
    private var msgWhat = ""

    // ---- memory / thermal samples
    private class Sample(val t: Long, val javaMb: Long, val nativeMb: Long, val thermal: Int, val hz: Float)

    private val samples = ArrayList<Sample>()
    private val sampler = object : Runnable {
        override fun run() {
            if (!enabled) return
            sample()
            handler?.postDelayed(this, 5000L)
        }
    }
    private var handler: Handler? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == KEY) {
            if (p.getBoolean(KEY, false)) start() else stopAndDump(true)
        }
    }

    /** Called once from MainActivity.onCreate. */
    fun attach(activity: Activity) {
        act = java.lang.ref.WeakReference(activity)
        val p = PreferenceManager.getDefaultSharedPreferences(activity.applicationContext)
        prefs = p
        p.unregisterOnSharedPreferenceChangeListener(prefListener)
        p.registerOnSharedPreferenceChangeListener(prefListener)
        (activity as? LifecycleOwner)?.lifecycle?.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (enabled) Thread({ dump(false) }, "p3x-dump").start()
            }
        })
        if (p.getBoolean(KEY, false)) start()
    }

    // ------------------------------------------------------------------ public marks

    fun mark(name: String, detail: String = "") {
        if (!enabled) return
        val e = Ev(SystemClock.uptimeMillis() - t0, name, detail)
        synchronized(events) {
            if (events.size < MAX_EVENTS) events += e
        }
    }

    /** Long-lived phase until changed (idle, player_open, queue_open ...). */
    fun phase(name: String) {
        if (!enabled) return
        basePhase = name
        mark("phase", name)
    }

    /** Short phase that wins over the base phase for [ms] (song change, queue gesture ...). */
    fun timedPhase(name: String, ms: Long) {
        if (!enabled) return
        timedPhase = name
        timedUntil = SystemClock.uptimeMillis() + ms
    }

    private fun phaseId(): Int {
        val name = if (SystemClock.uptimeMillis() < timedUntil) timedPhase else basePhase
        var i = phaseNames.indexOf(name)
        if (i < 0) {
            phaseNames += name
            i = phaseNames.size - 1
        }
        return i
    }

    // ------------------------------------------------------------------ recording

    private fun start() {
        val a = act?.get() ?: return
        if (enabled) return
        reset()
        enabled = true
        sessionName = "p3x-perf-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        thread = HandlerThread("p3x-perf").also { it.start() }
        handler = Handler(thread!!.looper)
        if (Build.VERSION.SDK_INT >= 24) {
            val l = Window.OnFrameMetricsAvailableListener { _, fm, _ -> onFrame(fm) }
            listener = l
            a.window.addOnFrameMetricsAvailableListener(l, handler!!)
        }
        Looper.getMainLooper().setMessageLogging(Printer { x ->
            if (x.startsWith(">>>>>")) {
                msgStart = SystemClock.uptimeMillis()
                msgWhat = x
                P3xProbe.busySince = msgStart
            } else if (x.startsWith("<<<<<")) {
                P3xProbe.busySince = 0L
                val d = SystemClock.uptimeMillis() - msgStart
                if (d >= 24L) recordSlow(d, msgWhat)
            }
        })
        sample()
        handler?.postDelayed(sampler, 5000L)
        mark("log_start", "${Build.MODEL} sdk ${Build.VERSION.SDK_INT}")
        P3xProbe.start(a.applicationContext)
        Toast.makeText(a, "Performance log is recording", Toast.LENGTH_SHORT).show()
    }

    private fun reset() {
        n = 0
        full = false
        phaseNames.clear()
        basePhase = "idle"
        timedPhase = ""
        timedUntil = 0L
        synchronized(events) { events.clear() }
        slow.clear()
        slowCount = 0
        samples.clear()
        sessionUri = null
        sessionFile = null
        t0 = SystemClock.uptimeMillis()
        wall0 = System.currentTimeMillis()
    }

    private fun recordSlow(d: Long, what: String) {
        slowCount++
        val t = SystemClock.uptimeMillis() - t0
        synchronized(slow) {
            slow += Slow(t, d, what.removePrefix(">>>>> Dispatching to ").take(160))
            if (slow.size > 400) {
                slow.sortByDescending { it.ms }
                while (slow.size > 150) slow.removeAt(slow.size - 1)
            }
        }
    }

    private fun sample() {
        val rt = Runtime.getRuntime()
        val java = (rt.totalMemory() - rt.freeMemory()) shr 20
        val nat = Debug.getNativeHeapAllocatedSize() shr 20
        var th = -1
        val a = act?.get()
        if (Build.VERSION.SDK_INT >= 29 && a != null) {
            th = (a.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus ?: -1
        }
        var hz = 0f
        try {
            hz = if (Build.VERSION.SDK_INT >= 30) a?.display?.refreshRate ?: 0f else 0f
        } catch (_: Throwable) {
        }
        synchronized(samples) { samples += Sample(SystemClock.uptimeMillis() - t0, java, nat, th, hz) }
    }

    private fun grow() {
        val c = fT.size * 2
        fT = fT.copyOf(c); fTotal = fTotal.copyOf(c); fInput = fInput.copyOf(c)
        fAnim = fAnim.copyOf(c); fLayout = fLayout.copyOf(c); fDraw = fDraw.copyOf(c)
        fSync = fSync.copyOf(c); fIssue = fIssue.copyOf(c); fSwap = fSwap.copyOf(c)
        fGpu = fGpu.copyOf(c); fDelay = fDelay.copyOf(c); fDeadline = fDeadline.copyOf(c)
        fPhase = fPhase.copyOf(c); fFirst = fFirst.copyOf(c)
    }

    private fun t10(ns: Long) = (ns / 100_000L).toInt() // nanoseconds -> tenths of ms

    private var p3xLastIv = 0L

    private fun onFrame(fm: FrameMetrics) {
        if (!enabled) return
        // some devices deliver every frame twice: count each vsync once
        val iv = fm.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        if (iv == p3xLastIv) return
        p3xLastIv = iv
        if (n >= MAX_FRAMES) {
            full = true
            return
        }
        if (n >= fT.size) grow()
        val i = n
        fT[i] = (SystemClock.uptimeMillis() - t0).toInt()
        fTotal[i] = t10(fm.getMetric(FrameMetrics.TOTAL_DURATION))
        fInput[i] = t10(fm.getMetric(FrameMetrics.INPUT_HANDLING_DURATION))
        fAnim[i] = t10(fm.getMetric(FrameMetrics.ANIMATION_DURATION))
        fLayout[i] = t10(fm.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION))
        fDraw[i] = t10(fm.getMetric(FrameMetrics.DRAW_DURATION))
        fSync[i] = t10(fm.getMetric(FrameMetrics.SYNC_DURATION))
        fIssue[i] = t10(fm.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION))
        fSwap[i] = t10(fm.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION))
        fDelay[i] = t10(fm.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION))
        fFirst[i] = fm.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L
        if (Build.VERSION.SDK_INT >= 31) {
            fGpu[i] = t10(fm.getMetric(FrameMetrics.GPU_DURATION))
            // DEADLINE is a timestamp: the real budget of this frame is deadline - intended vsync
            val dl = fm.getMetric(FrameMetrics.DEADLINE) - fm.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
            fDeadline[i] = if (dl in 3_000_000L..40_000_000L) t10(dl) else 167
        } else {
            fGpu[i] = 0
            fDeadline[i] = 166
        }
        fPhase[i] = phaseId()
        n = i + 1
    }

    // ------------------------------------------------------------------ output

    private fun stopAndDump(toast: Boolean) {
        if (!enabled) return
        dump(toast)
        val a = act?.get()
        if (Build.VERSION.SDK_INT >= 24 && a != null) {
            (listener as? Window.OnFrameMetricsAvailableListener)?.let {
                try {
                    a.window.removeOnFrameMetricsAvailableListener(it)
                } catch (_: Throwable) {
                }
            }
        }
        listener = null
        Looper.getMainLooper().setMessageLogging(null)
        P3xProbe.stop()
        handler?.removeCallbacks(sampler)
        thread?.quitSafely()
        thread = null
        handler = null
        enabled = false
    }

    /** Writes (or overwrites) the report of this session. */
    fun dump(toast: Boolean) {
        val a = act?.get() ?: return
        val report = try {
            buildReport(a)
        } catch (t: Throwable) {
            "report failed: $t"
        }
        val where = write(a, report)
        if (toast) {
            Toast.makeText(a, if (where != null) "Saved Download/$where" else "Could not save the log", Toast.LENGTH_LONG).show()
        }
    }

    private fun write(ctx: Context, text: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val cr = ctx.contentResolver
                val uri = sessionUri ?: cr.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, sessionName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }
                )?.also { sessionUri = it }
                if (uri == null) return null
                cr.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            } else {
                val f = sessionFile ?: File(ctx.getExternalFilesDir(null), sessionName).also { sessionFile = it }
                f.writeText(text)
            }
            sessionName
        } catch (_: Throwable) {
            null
        }
    }

    private fun pct(a: IntArray, len: Int, p: Double): Double {
        if (len == 0) return 0.0
        val c = a.copyOf(len)
        c.sort()
        return c[((len - 1) * p).toInt().coerceIn(0, len - 1)] / 10.0
    }

    private fun avg(a: IntArray, len: Int): Double {
        if (len == 0) return 0.0
        var s = 0L
        for (i in 0 until len) s += a[i]
        return s / 10.0 / len
    }

    /** a frame is dropped when it took longer than its own deadline */
    private fun jank(i: Int, budget: Double): Boolean {
        val dl = if (fDeadline[i] in 30..400) fDeadline[i] / 10.0 else budget
        return fTotal[i] / 10.0 > dl
    }

    private fun f1(d: Double) = String.format(Locale.US, "%.1f", d)

    private fun buildReport(a: Activity): String {
        val len = n
        val dur = (SystemClock.uptimeMillis() - t0).coerceAtLeast(1L)
        val sb = StringBuilder(32_000)
        val refresh = try {
            if (Build.VERSION.SDK_INT >= 30) a.display?.refreshRate else
                @Suppress("DEPRECATION") a.windowManager.defaultDisplay.refreshRate
        } catch (_: Throwable) {
            null
        } ?: 60f
        val budget = 1000.0 / refresh
        var janky = 0
        var severe = 0
        for (i in 0 until len) {
            if (jank(i, budget)) janky++
            if (fTotal[i] / 10.0 > 50.0) severe++
        }
        sb.append("P3X PERFORMANCE REPORT\n")
        sb.append("======================\n")
        sb.append("device: ${Build.MANUFACTURER} ${Build.MODEL}, android sdk ${Build.VERSION.SDK_INT}\n")
        sb.append("display: ${f1(refresh.toDouble())} Hz (frame budget ${f1(budget)} ms)\n")
        val am = a.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        sb.append("ram: total ${mi.totalMem shr 20} MB, free ${mi.availMem shr 20} MB, low=${mi.lowMemory}, java heap limit ${am.memoryClass} MB\n")
        sb.append("recording: ${dur / 1000} s, frames ${len}${if (full) " (buffer full, later frames dropped)" else ""}\n")
        sb.append("automatic quality: level ${P3xAuto.level} (0 full quality, 3 most reduced)\n")
        sb.append("settings: ")
        prefs?.all?.entries?.filter { it.key.startsWith("opt_") || it.key.startsWith("p3x_") }
            ?.sortedBy { it.key }?.forEach { sb.append("${it.key}=${it.value} ") }
        sb.append("\n\n")

        // ---- verdict
        sb.append("VERDICT\n-------\n")
        if (len < 30) {
            sb.append("Too few frames recorded. Use the app for at least 30 seconds, including the thing that lags.\n")
        } else {
            val p50 = pct(fTotal, len, 0.5); val p95 = pct(fTotal, len, 0.95); val p99 = pct(fTotal, len, 0.99)
            sb.append("frames over budget: $janky of $len (${f1(100.0 * janky / len)} %), over 50 ms: $severe\n")
            sb.append("average frames per second while drawing: ${f1(len * 1000.0 / dur)}\n")
            sb.append("frame time p50 ${f1(p50)} ms, p95 ${f1(p95)} ms, p99 ${f1(p99)} ms\n")
            val gpu95 = pct(fGpu, len, 0.95)
            val swap95 = pct(fSwap, len, 0.95)
            val lay95 = pct(fLayout, len, 0.95)
            val draw95 = pct(fDraw, len, 0.95)
            val anim95 = pct(fAnim, len, 0.95)
            val delay95 = pct(fDelay, len, 0.95)
            val sync95 = pct(fSync, len, 0.95)
            val issue95 = pct(fIssue, len, 0.95)
            if (Build.VERSION.SDK_INT >= 31 && gpu95 > budget) sb.append("* GPU is the bottleneck: p95 GPU time ${f1(gpu95)} ms is above the ${f1(budget)} ms budget. Reduce overdraw, full-screen blends, big bitmaps, blur and layers.\n")
            if (swap95 > budget * 0.6) sb.append("* The CPU waits on the GPU (swap buffers p95 ${f1(swap95)} ms). Same cause as above: GPU-bound frames.\n")
            if (lay95 + draw95 + anim95 > budget) sb.append("* Main thread UI work is too slow: animation+layout+draw p95 = ${f1(anim95 + lay95 + draw95)} ms. Look at the slow-message list.\n")
            if (delay95 > 6.0) sb.append("* Frames start late (vsync delay p95 ${f1(delay95)} ms): the main thread was busy with other work before drawing. Look at the slow-message list.\n")
            if (sync95 > 6.0) sb.append("* Bitmap uploads are slow (sync p95 ${f1(sync95)} ms): large images being uploaded to the GPU.\n")
            if (issue95 > budget * 0.5) sb.append("* Many draw commands (issue p95 ${f1(issue95)} ms): too many views/drawables drawn per frame.\n")
            if (p95 <= budget) sb.append("* Rendering is healthy overall: 95% of frames fit the budget.\n")
        }
        sb.append("\n")

        // ---- stages
        sb.append("STAGES (milliseconds)\n---------------------\n")
        sb.append(String.format(Locale.US, "%-14s %8s %8s %8s %8s\n", "stage", "avg", "p95", "p99", "max"))
        fun row(name: String, arr: IntArray) {
            var mx = 0
            for (i in 0 until len) if (arr[i] > mx) mx = arr[i]
            sb.append(String.format(Locale.US, "%-14s %8s %8s %8s %8s\n", name, f1(avg(arr, len)), f1(pct(arr, len, 0.95)), f1(pct(arr, len, 0.99)), f1(mx / 10.0)))
        }
        row("total", fTotal); row("vsync delay", fDelay); row("input", fInput); row("animation", fAnim)
        row("layout", fLayout); row("draw", fDraw); row("sync/upload", fSync); row("issue cmds", fIssue)
        row("swap buffers", fSwap)
        if (Build.VERSION.SDK_INT >= 31) row("gpu", fGpu)
        sb.append("histogram of total frame time: ")
        val edges = doubleArrayOf(8.0, 12.0, 16.7, 25.0, 33.3, 50.0, 100.0, 1e9)
        val names = arrayOf("<=8", "<=12", "<=16.7", "<=25", "<=33", "<=50", "<=100", ">100")
        val cnt = IntArray(edges.size)
        for (i in 0 until len) {
            val ms = fTotal[i] / 10.0
            var k = 0
            while (ms > edges[k]) k++
            cnt[k]++
        }
        for (k in edges.indices) sb.append("${names[k]}:${cnt[k]} ")
        sb.append("\n\n")

        // ---- phases
        sb.append("PHASES\n------\n")
        sb.append(String.format(Locale.US, "%-18s %7s %7s %7s %7s %7s %7s %7s %7s\n", "phase", "frames", "jank%", "avg", "p95", "max", "gpu95", "swap", "draw"))
        for (pi in phaseNames.indices) {
            var c = 0; var jk = 0
            val tot = IntArray(len); val gp = IntArray(len); val sw = IntArray(len); val dr = IntArray(len)
            for (i in 0 until len) if (fPhase[i] == pi) {
                tot[c] = fTotal[i]; gp[c] = fGpu[i]; sw[c] = fSwap[i]; dr[c] = fDraw[i]
                if (jank(i, budget)) jk++
                c++
            }
            if (c == 0) continue
            var mx = 0
            for (i in 0 until c) if (tot[i] > mx) mx = tot[i]
            sb.append(String.format(Locale.US, "%-18s %7d %7s %7s %7s %7s %7s %7s %7s\n", phaseNames[pi], c, f1(100.0 * jk / c), f1(avg(tot, c)), f1(pct(tot, c, 0.95)), f1(mx / 10.0), f1(pct(gp, c, 0.95)), f1(avg(sw, c)), f1(avg(dr, c))))
        }
        sb.append("\n")

        // ---- timeline: every second that had jank
        sb.append("TIMELINE (seconds with dropped frames)\n--------------------------------------\n")
        val secs = (dur / 1000L + 1).toInt()
        val sc = IntArray(secs); val sj = IntArray(secs); val sm = IntArray(secs); val sp = IntArray(secs)
        for (i in 0 until len) {
            val s = (fT[i] / 1000).coerceIn(0, secs - 1)
            sc[s]++
            if (jank(i, budget)) sj[s]++
            if (fTotal[i] > sm[s]) sm[s] = fTotal[i]
            sp[s] = fPhase[i]
        }
        val evCopy = synchronized(events) { ArrayList(events) }
        for (s in 0 until secs) {
            if (sj[s] == 0) continue
            val evs = evCopy.filter { it.t / 1000 == s.toLong() }.joinToString(", ") { it.name + (if (it.detail.isNotEmpty()) "(" + it.detail.take(24) + ")" else "") }
            sb.append(String.format(Locale.US, "t=%4ds frames=%3d dropped=%3d worst=%6s ms phase=%s  %s\n", s, sc[s], sj[s], f1(sm[s] / 10.0), phaseNames.getOrElse(sp[s]) { "?" }, evs.take(180)))
        }
        sb.append("\n")

        // ---- worst frames
        sb.append("WORST 40 FRAMES\n---------------\n")
        val idx = (0 until len).sortedByDescending { fTotal[it] }.take(40)
        for (i in idx) {
            val near = evCopy.filter { kotlin.math.abs(it.t - fT[i]) < 400 }.joinToString(", ") { "${it.name}@${it.t - fT[i]}" }
            sb.append("t=${fT[i] / 1000.0}s total=${f1(fTotal[i] / 10.0)} delay=${f1(fDelay[i] / 10.0)} anim=${f1(fAnim[i] / 10.0)} layout=${f1(fLayout[i] / 10.0)} draw=${f1(fDraw[i] / 10.0)} sync=${f1(fSync[i] / 10.0)} issue=${f1(fIssue[i] / 10.0)} swap=${f1(fSwap[i] / 10.0)} gpu=${f1(fGpu[i] / 10.0)} first=${fFirst[i]} phase=${phaseNames.getOrElse(fPhase[i]) { "?" }} events[${near.take(150)}]\n")
        }
        sb.append("\n")

        // ---- slow main thread work
        sb.append("SLOW MAIN-THREAD MESSAGES (>= 24 ms, total $slowCount)\n-------------------------------------------------\n")
        val sl = synchronized(slow) { slow.sortedByDescending { it.ms }.take(40) }
        for (s in sl) sb.append("t=${s.t / 1000.0}s ${s.ms} ms  ${s.what}\n")
        sb.append("\n")

        // ---- memory
        sb.append("MEMORY / THERMAL (every 5 s)\n----------------------------\n")
        val sm2 = synchronized(samples) { ArrayList(samples) }
        for (s in sm2) sb.append("t=${s.t / 1000}s java=${s.javaMb} MB native=${s.nativeMb} MB thermal=${s.thermal} display=${f1(s.hz.toDouble())} Hz\n")
        sb.append("(thermal: 0 none, 1 light, 2 moderate, 3 severe, 4 critical)\n\n")

        // ---- events
        sb.append("EVENTS\n------\n")
        for (e in evCopy) sb.append("t=${e.t / 1000.0}s  ${e.name}  ${e.detail}\n")
        sb.append(P3xProbe.report())
        return sb.toString()
    }
}
