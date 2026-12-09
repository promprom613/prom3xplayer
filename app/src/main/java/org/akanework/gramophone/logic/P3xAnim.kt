package org.akanework.gramophone.logic

import android.animation.Animator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import androidx.recyclerview.widget.DefaultItemAnimator
import java.util.WeakHashMap
import kotlin.math.roundToLong

/**
 * THE one animation speed of prom3xplayer, no matter what the system animation scale is.
 *
 * It is a DURATION multiplier on Android's default timings: 1.0 = stock Android speed, lower =
 * faster, higher = slower. 0.3 is what a 0.3x system scale looks like. Change this one number.
 */
const val P3X_ANIM_SPEED = 0.45f

/**
 * All durations in the code are written as "stock 1x" milliseconds. This object turns them into
 * what the user really sees: base * [P3X_ANIM_SPEED], independent of the system setting.
 *
 * Android multiplies every Animator by Settings.Global.ANIMATOR_DURATION_SCALE, so for animators
 * the app creates the duration is divided by that scale first ([ms]). When the system scale is 0
 * Android skips animators completely; then the app's own animations run on a Choreographer
 * (see [P3xViewAnim] and [p3xStart]).
 */
object P3xAnim {
    @Volatile
    private var sys = 1f
    private var inited = false

    fun init(context: Context) {
        if (inited) return
        inited = true
        val app = context.applicationContext ?: context
        val resolver = app.contentResolver
        fun read() {
            sys = try {
                Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            } catch (_: Throwable) {
                1f
            }
        }
        read()
        try {
            resolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = read()
                })
        } catch (_: Throwable) {
        }
    }

    /** True when Android lets Animators run (system scale above 0). */
    fun animatorsOn() = sys > 0.001f

    /** What the user should really see, in ms, for a duration written as stock 1x. */
    private fun speed() = if (P3xOpt.on("opt_fast_anim")) P3X_ANIM_SPEED * 0.5f else P3X_ANIM_SPEED

    fun real(baseMs: Long): Long = (baseMs * speed()).roundToLong().coerceAtLeast(1L)

    /** Duration to hand to an Animator so that it really lasts [real]. */
    fun ms(baseMs: Long): Long {
        val s = sys
        return if (s > 0.001f) (baseMs * speed() / s).roundToLong().coerceAtLeast(1L)
        else real(baseMs)
    }

    fun ms(baseMs: Int): Long = ms(baseMs.toLong())

    /** Duration to hand to an Animator so that it lasts exactly [realMs] on screen. */
    fun exact(realMs: Long): Long {
        val s = sys
        return if (s > 0.001f) (realMs / s).roundToLong().coerceAtLeast(1L) else realMs
    }

    /** For view Animation objects (R.anim.*): not scaled by Android, so just the speed constant. */
    fun load(context: Context, resId: Int): Animation =
        AnimationUtils.loadAnimation(context, resId).also {
            it.duration = real(it.duration)
        }

    // ------------------------------------------------------------ manual (scale 0) driver

    private val manualAnims = WeakHashMap<Animator, Runnable>()
    private val manualViews = WeakHashMap<View, Runnable>()

    internal fun isManualRunning(a: Animator) = manualAnims.containsKey(a)

    /** Starts [a] (whose duration is already set by the caller as [ms]) honoring scale 0. */
    fun start(a: ValueAnimator, baseMs: Long) {
        if (animatorsOn()) {
            a.start()
            return
        }
        cancelManual(a)
        val total = real(baseMs)
        val delay = a.startDelay
        val choreo = Choreographer.getInstance()
        var t0 = -1L
        var started = false
        val frame = object : Choreographer.FrameCallback, Runnable {
            var live = true
            override fun run() {
                live = false
            }

            override fun doFrame(frameTimeNanos: Long) {
                if (!live) return
                val now = frameTimeNanos / 1_000_000L
                if (t0 < 0) t0 = now
                val el = now - t0 - delay
                if (el < 0) {
                    choreo.postFrameCallback(this)
                    return
                }
                if (!started) {
                    started = true
                    a.listeners?.toList()?.forEach { it.onAnimationStart(a) }
                }
                val f = (el.toFloat() / total).coerceIn(0f, 1f)
                try {
                    a.setCurrentFraction(f)
                } catch (_: Throwable) {
                }
                if (f >= 1f) {
                    manualAnims.remove(a)
                    a.listeners?.toList()?.forEach { it.onAnimationEnd(a) }
                } else choreo.postFrameCallback(this)
            }
        }
        manualAnims[a] = frame
        choreo.postFrameCallback(frame)
    }

    fun cancelManual(a: Animator) {
        (manualAnims.remove(a))?.run()
    }

    /** animator.cancel() that also stops a manual (scale 0) run. */
    fun cancel(a: ValueAnimator?) {
        if (a == null) return
        cancelManual(a)
        a.cancel()
    }

    /** animator.end() that also stops a manual (scale 0) run first, so listeners fire once. */
    fun end(a: ValueAnimator?) {
        if (a == null) return
        val r = manualAnims.remove(a)
        if (r != null) {
            r.run()
            a.listeners?.toList()?.forEach { it.onAnimationEnd(a) }
        } else a.end()
    }

    internal fun runView(v: View, w: P3xViewAnim) {
        cancelManualView(v)
        val total = real(w.base)
        val interp = w.interp ?: AccelerateDecelerateInterpolator()
        val a0 = v.alpha
        val x0 = v.translationX
        val y0 = v.translationY
        val sx0 = v.scaleX
        val sy0 = v.scaleY
        val choreo = Choreographer.getInstance()
        var t0 = -1L
        val frame = object : Choreographer.FrameCallback, Runnable {
            var live = true
            override fun run() {
                live = false
            }

            override fun doFrame(frameTimeNanos: Long) {
                if (!live) return
                val now = frameTimeNanos / 1_000_000L
                if (t0 < 0) t0 = now
                val f = ((now - t0).toFloat() / total).coerceIn(0f, 1f)
                val e = interp.getInterpolation(f)
                w.a?.let { v.alpha = a0 + (it - a0) * e }
                w.x?.let { v.translationX = x0 + (it - x0) * e }
                w.y?.let { v.translationY = y0 + (it - y0) * e }
                w.sx?.let { v.scaleX = sx0 + (it - sx0) * e }
                w.sy?.let { v.scaleY = sy0 + (it - sy0) * e }
                if (f >= 1f) {
                    manualViews.remove(v)
                    w.end?.run()
                } else choreo.postFrameCallback(this)
            }
        }
        manualViews[v] = frame
        choreo.postFrameCallback(frame)
    }

    fun cancelManualView(v: View) {
        (manualViews.remove(v))?.run()
    }
}

/**
 * Drop-in for view.animate() chains: same calls, but the duration is the app's own speed and it
 * also works when the system animation scale is 0.
 */
class P3xViewAnim(private val v: View) {
    internal var a: Float? = null
    internal var x: Float? = null
    internal var y: Float? = null
    internal var sx: Float? = null
    internal var sy: Float? = null
    internal var base = 300L
    internal var interp: TimeInterpolator? = null
    internal var end: Runnable? = null

    fun alpha(value: Float) = apply { a = value }
    fun translationX(value: Float) = apply { x = value }
    fun translationY(value: Float) = apply { y = value }
    fun scaleX(value: Float) = apply { sx = value }
    fun scaleY(value: Float) = apply { sy = value }

    /** Stock 1x milliseconds, like every other duration in the app. */
    fun setDuration(baseMs: Long) = apply { base = baseMs }
    fun setInterpolator(i: TimeInterpolator?) = apply { interp = i }
    fun withEndAction(r: Runnable) = apply { end = r }

    fun start() {
        if (P3xAnim.animatorsOn()) {
            val p = v.animate()
            a?.let { p.alpha(it) }
            x?.let { p.translationX(it) }
            y?.let { p.translationY(it) }
            sx?.let { p.scaleX(it) }
            sy?.let { p.scaleY(it) }
            p.setDuration(P3xAnim.ms(base))
            interp?.let { p.setInterpolator(it) }
            end?.let { p.withEndAction(it) }
            p.start()
        } else {
            v.animate().cancel()
            P3xAnim.runView(v, this)
        }
    }
}

/** Replaces view.animate(). */
fun View.p3xAnimate(): P3xViewAnim = P3xViewAnim(this)

/** Replaces view.animate().cancel(). */
fun View.p3xCancel() {
    animate().cancel()
    P3xAnim.cancelManualView(this)
}

/** Starts a ValueAnimator whose duration was set with P3xAnim.ms(baseMs). */
fun ValueAnimator.p3xStart(baseMs: Long) = P3xAnim.start(this, baseMs)

/** List add/remove/move/change animations at the app's speed. */
class P3xItemAnimator : DefaultItemAnimator() {
    override fun getAddDuration() = P3xAnim.ms(super.getAddDuration())
    override fun getRemoveDuration() = P3xAnim.ms(super.getRemoveDuration())
    override fun getMoveDuration() = P3xAnim.ms(super.getMoveDuration())
    override fun getChangeDuration() = P3xAnim.ms(super.getChangeDuration())
}
