package org.akanework.gramophone.logic

import android.app.Activity
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.preference.PreferenceManager

/**
 * Automatic quality. Watches how many frames of the app window miss their deadline while things
 * are animating. While everything is smooth nothing is touched (full quality). When frames keep
 * dropping it switches on, step by step, the cheapest effects from the Optimization screen, and
 * gives them back after a long smooth stretch. The user's own switches always win (they are
 * additive), and Settings > Optimization > Automatic quality turns this off.
 *
 * Level 0: everything as designed.
 * Level 1: slower tick animations (marquee, seek, bars), no text shadows. Almost invisible.
 * Level 2: lighter blur, no list animations, slower progress redraw.
 * Level 3: instant color changes, no background crossfade, no equalizer bars, faster animations.
 */
object P3xAuto {
    private const val KEY_ENABLED = "p3x_auto_quality"
    private const val KEY_LEVEL = "p3x_auto_level"
    private const val EVAL_MS = 2000L
    private const val MIN_FRAMES = 50
    private const val OVER_NS = 17_500_000L // a frame longer than this missed a 60 Hz deadline

    @Volatile
    var level = 0
        private set

    @Volatile
    private var enabled = true

    private val l1 = setOf("opt_lite_ticks", "opt_no_shadow")
    private val l2 = l1 + setOf("opt_blur_light", "opt_no_item_anim", "opt_slow_progress")
    private val l3 = l2 + setOf("opt_snap_colors", "opt_no_crossfade", "opt_no_bars", "opt_no_live_bg", "opt_fast_anim")

    /** true when the automatic level currently asks for this option */
    fun wants(key: String): Boolean {
        if (!enabled) return false
        return when (level) {
            0 -> false
            1 -> key in l1
            2 -> key in l2
            else -> key in l3
        }
    }

    private var prefs: SharedPreferences? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var listener: Any? = null
    private var attachedTo: java.lang.ref.WeakReference<Activity>? = null

    private var t0 = 0L
    private var frames = 0
    private var over = 0
    private var badStreak = 0
    private var goodStreak = 0
    private var changedAt = 0L
    private var lastDownAt = 0L
    private var floor = 0
    private var floorUntil = 0L
    private var trial = -1.0
    private var trialWindows = 0
    private var blocked = false

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == KEY_ENABLED) {
            enabled = p.getBoolean(KEY_ENABLED, true)
            if (!enabled) setLevel(0, "switched off")
        }
    }

    fun attach(activity: Activity) {
        if (Build.VERSION.SDK_INT < 24) return
        val p = PreferenceManager.getDefaultSharedPreferences(activity.applicationContext)
        prefs = p
        enabled = p.getBoolean(KEY_ENABLED, true)
        p.unregisterOnSharedPreferenceChangeListener(prefListener)
        p.registerOnSharedPreferenceChangeListener(prefListener)
        // start one step more optimistic than where the last session ended
        level = 0
        trial = -1.0
        blocked = false
        t0 = SystemClock.uptimeMillis()
        detach()
        attachedTo = java.lang.ref.WeakReference(activity)
        val th = HandlerThread("p3x-auto").also { it.start() }
        thread = th
        val h = Handler(th.looper)
        handler = h
        val l = Window.OnFrameMetricsAvailableListener { _, fm, _ -> onFrame(fm) }
        listener = l
        activity.window.addOnFrameMetricsAvailableListener(l, h)
        h.postDelayed(evalRun, EVAL_MS)
    }

    private fun detach() {
        val a = attachedTo?.get()
        val l = listener as? Window.OnFrameMetricsAvailableListener
        if (a != null && l != null) {
            try {
                a.window.removeOnFrameMetricsAvailableListener(l)
            } catch (_: Throwable) {
            }
        }
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        thread = null
        handler = null
        listener = null
    }

    private fun onFrame(fm: FrameMetrics) {
        if (fm.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
        synchronized(this) {
            frames++
            if (fm.getMetric(FrameMetrics.TOTAL_DURATION) > OVER_NS) over++
        }
    }

    private val evalRun = object : Runnable {
        override fun run() {
            evaluate()
            handler?.postDelayed(this, EVAL_MS)
        }
    }

    private fun evaluate() {
        val f: Int
        val o: Int
        synchronized(this) {
            f = frames; o = over; frames = 0; over = 0
        }
        val now = SystemClock.uptimeMillis()
        if (!enabled || now - t0 < 12_000L) return // app start is always heavy: ignore
        if (f < MIN_FRAMES) return // nothing is animating: no information, no change
        val ratio = o.toDouble() / f
        if (trial >= 0) {
            if (++trialWindows < 3) return
            val helped = ratio <= trial * 0.75
            trial = -1.0
            if (!helped) {
                blocked = true
                setLevel(level - 1, "did not help, undone")
                return
            }
        }
        when {
            ratio >= 0.35 -> {
                badStreak++
                goodStreak = 0
            }
            ratio <= 0.12 -> {
                goodStreak++
                badStreak = 0
            }
            else -> {
                badStreak = 0
                goodStreak = 0
            }
        }
        if (badStreak >= 2 && level < 2 && !blocked && now - changedAt >= 8_000L) {
            // dropping again soon after giving effects back: keep this level for a while
            if (now - lastDownAt < 90_000L) {
                floor = level + 1
                floorUntil = now + 10 * 60_000L
            }
            trial = ratio
            trialWindows = 0
            setLevel(level + 1, "frames dropped ${(ratio * 100).toInt()}%")
        } else if (goodStreak >= 4 && level > 0 && now - changedAt >= 20_000L) {
            val minLevel = if (now < floorUntil) floor else 0
            if (level > minLevel) {
                lastDownAt = now
                setLevel(level - 1, "smooth for a while")
            }
        }
    }

    private fun setLevel(l: Int, why: String) {
        val nl = l.coerceIn(0, 3)
        if (nl == level) return
        level = nl
        changedAt = SystemClock.uptimeMillis()
        badStreak = 0
        goodStreak = 0
        prefs?.edit()?.putInt(KEY_LEVEL, nl)?.apply()
        P3xPerf.mark("auto_quality", "level $nl ($why)")
    }
}
