package org.akanework.gramophone.logic

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PerformanceHintManager
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import androidx.annotation.RequiresApi
import java.io.File

/**
 * Tells Android the UI is busy right now (a performance hint session on the main and render
 * threads), so the CPU and GPU clocks stay up after the finger lifts instead of dropping the
 * moment the touch boost ends. Does nothing where the device has no hint support.
 */
object P3xBoost {
    private val main = Handler(Looper.getMainLooper())
    private var session: Any? = null
    private var tried = false
    private var until = 0L
    private var running = false
    private var last = 0L

    fun poke(context: Context, ms: Long = 1500L) {
        if (Build.VERSION.SDK_INT < 31) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { poke(context, ms) }
            return
        }
        until = maxOf(until, SystemClock.uptimeMillis() + ms)
        if (!tried) {
            tried = true
            open(context.applicationContext)
        }
        if (session != null && !running) {
            running = true
            last = 0L
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    @RequiresApi(31)
    private fun open(ctx: Context) {
        try {
            val pm = ctx.getSystemService(PerformanceHintManager::class.java) ?: run {
                P3xPerf.mark("boost", "no hint manager")
                return
            }
            val tids = ArrayList<Int>()
            tids.add(Process.myTid())
            val rt = renderTid()
            if (rt > 0) tids.add(rt)
            session = pm.createHintSession(tids.toIntArray(), 8_000_000L)
            P3xPerf.mark("boost", if (session != null) "hint session ok" else "not supported")
        } catch (t: Throwable) {
            P3xPerf.mark("boost", "failed: $t")
        }
    }

    private fun renderTid(): Int {
        try {
            File("/proc/self/task").listFiles()?.forEach { t ->
                if (File(t, "comm").readText().trim() == "RenderThread") return t.name.toInt()
            }
        } catch (_: Throwable) {
        }
        return 0
    }

    @RequiresApi(31)
    private fun report(ts: Long) {
        val s = session as? PerformanceHintManager.Session ?: return
        val dt = if (last > 0L) ts - last else 16_000_000L
        last = ts
        // always a bit above the 8 ms target: "more headroom now"
        s.reportActualWorkDuration(dt.coerceIn(12_000_000L, 24_000_000L))
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (SystemClock.uptimeMillis() > until || session == null) {
                running = false
                return
            }
            if (Build.VERSION.SDK_INT >= 31) report(frameTimeNanos)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
}
