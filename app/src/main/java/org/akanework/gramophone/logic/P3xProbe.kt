package org.akanework.gramophone.logic

import android.content.Context
import android.os.*
import android.os.strictmode.Violation
import android.provider.Settings
import java.io.File
import java.util.concurrent.Executors

/** Extra probes for the performance log: who blocks the main thread, and what eats CPU and memory. */
object P3xProbe {
    @Volatile var busySince = 0L
    @Volatile private var running = false
    private var t0 = 0L
    private var oldPolicy: StrictMode.ThreadPolicy? = null

    private class Hit(var count: Int = 0, var worst: Long = 0, var at: Long = 0, var stack: String = "")

    private val stuck = HashMap<String, Hit>()
    private val io = HashMap<String, Hit>()
    private val seconds = ArrayList<String>()
    private var cpu0 = emptyMap<String, Long>()
    private var gc0 = LongArray(3)
    private var device = ""

    private fun gc() = longArrayOf(*listOf("art.gc.gc-count", "art.gc.gc-time", "art.gc.blocking-gc-time")
        .map { Debug.getRuntimeStat(it)?.toLongOrNull() ?: 0L }.toLongArray())

    private fun appFrame(s: Array<StackTraceElement>) =
        s.firstOrNull { it.className.startsWith("org.akanework") && !it.className.contains("P3xP") }

    private fun add(map: HashMap<String, Hit>, s: Array<StackTraceElement>, ms: Long) = synchronized(map) {
        val key = "${appFrame(s) ?: "(no app code)"}  <  ${s.firstOrNull()}"
        val h = map.getOrPut(key) { Hit() }
        h.count++
        if (ms >= h.worst) {
            h.worst = ms
            h.at = SystemClock.uptimeMillis() - t0
            h.stack = s.take(14).joinToString("") { "      $it\n" }
        }
    }

    /** CPU ticks (10 ms each) used so far by every thread of the app, by thread name. */
    private fun threadCpu(): Map<String, Long> {
        val out = HashMap<String, Long>()
        File("/proc/self/task").listFiles()?.forEach { dir ->
            runCatching {
                val s = File(dir, "stat").readText()
                val name = s.substring(s.indexOf('(') + 1, s.lastIndexOf(')'))
                val f = s.substring(s.lastIndexOf(')') + 2).split(' ')
                out[name] = (out[name] ?: 0L) + f[11].toLong() + f[12].toLong()
            }
        }
        return out
    }

    fun start(c: Context) {
        stop()
        synchronized(stuck) { stuck.clear() }
        synchronized(io) { io.clear() }
        synchronized(seconds) { seconds.clear() }
        t0 = SystemClock.uptimeMillis()
        busySince = 0L
        cpu0 = threadCpu()
        gc0 = gc()
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        device = "app ${c.packageManager.getPackageInfo(c.packageName, 0).versionName}, " +
            "power save=${pm.isPowerSaveMode}, animator scale=" +
            Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) +
            ", cores=${Runtime.getRuntime().availableProcessors()}"
        if (Build.VERSION.SDK_INT >= 28) {
            oldPolicy = StrictMode.getThreadPolicy()
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads().detectDiskWrites().detectNetwork()
                    .penaltyListener(Executors.newSingleThreadExecutor()) { v: Violation ->
                        add(io, v.stackTrace, 0)
                    }.build()
            )
        }
        running = true
        val main = Looper.getMainLooper().thread
        Thread({
            var next = SystemClock.uptimeMillis() + 1000
            var lastCpu = Process.getElapsedCpuTime()
            var lastGc = gc()
            while (running) {
                SystemClock.sleep(if (busySince == 0L) 24L else 12L)
                val now = SystemClock.uptimeMillis()
                val since = busySince
                if (since != 0L && now - since >= 32) add(stuck, main.stackTrace, now - since)
                if (now >= next) {
                    next = now + 1000
                    val cpu = Process.getElapsedCpuTime()
                    val g = gc()
                    val m = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
                    synchronized(seconds) {
                        if (seconds.size < 900) seconds.add(
                            "t=${(now - t0) / 1000}s cpu=${(cpu - lastCpu) / 10}% gc=${g[0] - lastGc[0]} (${g[1] - lastGc[1]} ms) " +
                                "threads=${Thread.activeCount()} main=${main.state} pss=${m.totalPss / 1024} MB " +
                                "graphics=${(m.getMemoryStat("summary.graphics")?.toIntOrNull() ?: 0) / 1024} MB"
                        )
                    }
                    lastCpu = cpu
                    lastGc = g
                }
            }
        }, "p3x-probe").start()
    }

    fun stop() {
        if (!running) return
        running = false
        busySince = 0L
        oldPolicy?.let { StrictMode.setThreadPolicy(it) }
        oldPolicy = null
    }

    fun report(): String = buildString {
        fun hits(title: String, map: HashMap<String, Hit>, timed: Boolean) {
            append("\n$title\n${"-".repeat(title.length)}\n")
            val list = synchronized(map) { map.entries.sortedByDescending { it.value.count }.take(15) }
            if (list.isEmpty()) append("nothing caught\n")
            for ((k, h) in list) {
                append("${h.count}x")
                if (timed) append("  worst ${h.worst} ms at t=${h.at / 1000}s")
                append("  $k\n${h.stack}")
            }
        }
        append("\nDEVICE\n------\n$device\n")
        hits("WHAT BLOCKED THE MAIN THREAD (samples while stuck >= 32 ms)", stuck, true)
        hits("DISK / NETWORK ON THE MAIN THREAD", io, false)
        append("\nCPU BY THREAD (ms)\n------------------\n")
        threadCpu().map { it.key to (it.value - (cpu0[it.key] ?: 0L)) * 10 }
            .sortedByDescending { it.second }.take(15).forEach { append("${it.second}  ${it.first}\n") }
        val g = gc()
        append("\nGARBAGE COLLECTION\n------------------\nruns=${g[0] - gc0[0]} total=${g[1] - gc0[1]} ms blocking=${g[2] - gc0[2]} ms\n")
        append("\nEVERY SECOND (cpu 100% = one core)\n----------------------------------\n")
        synchronized(seconds) { seconds.forEach { append(it).append('\n') } }
    }
}
