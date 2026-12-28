package org.akanework.gramophone.logic

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import kotlin.math.pow

/** The accent color of the current song's color scheme, shared with the song lists. */
object P3xAccent {
    /** what is on screen right now; fades between songs */
    @Volatile
    var color: Int = 0xFFFFFFFF.toInt()
        private set

    private var song = 0xFFFFFFFF.toInt()

    /** the same color, observable by Compose screens */
    val live = androidx.compose.runtime.mutableIntStateOf(0xFFFFFFFF.toInt())
    private var idle = true
    private var target = 0xFFFFFFFF.toInt()
    private var anim: android.animation.ValueAnimator? = null
    private val drawables = ArrayList<java.lang.ref.WeakReference<Drawable>>()

    /** the new song's color at once, for the player screen which runs its own fade */
    val latest: Int get() = song

    fun register(d: Drawable) {
        synchronized(drawables) {
            drawables.removeAll { it.get() == null }
            drawables.add(java.lang.ref.WeakReference(d))
        }
    }

    fun set(c: Int) {
        song = c
        Handler(Looper.getMainLooper()).post { retarget() }
    }

    /** nothing loaded in the player: everything goes back to white */
    fun setIdle(v: Boolean) {
        idle = v
        retarget()
    }

    private fun retarget() {
        val c = if (idle) 0xFFFFFFFF.toInt() else song
        if (c == target) return
        target = c
        P3xAnim.cancel(anim)
        anim = android.animation.ValueAnimator.ofArgb(color, c).apply {
            duration = P3xAnim.ms(1300L)
            addUpdateListener {
                color = it.animatedValue as Int
                live.intValue = color
                val live = synchronized(drawables) { drawables.mapNotNull { r -> r.get() } }
                live.forEach { d -> d.invalidateSelf() }
                P3xTint.poke()
            }
            P3xAnim.start(this, 1300L)
        }
    }
}

/**
 * Background of a song row: a soft accent band while the song is playing (with equalizer
 * bars spread over the whole row) and/or a stronger tint when the row is selected.
 */
class P3xRowDecor(private val density: Float) : Drawable(), Animatable {
    var playing = false
        set(v) {
            field = v
            invalidateSelf()
        }
    var selected = false
        set(v) {
            field = v
            invalidateSelf()
        }
    var animate = false
        set(v) {
            field = v
            if (P3xOpt.on("opt_no_bars")) {
                stop()
                life = if (v) 1f else 0f
                invalidateSelf()
            } else if (v) {
                start()
            } else if (!running) {
                rest()
            } // else: keep ticking until the bars have settled
        }

    /** 0 = flat (paused), 1 = bars alive */
    private var life = 0f
    private var resting = false

    private fun rest() {
        life = 0f
        cur.fill(0f)
        invalidateSelf()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var cur = FloatArray(0)
    private val bands = FloatArray(P3xSpectrum.BANDS)
    private var lastCount = 0
    private var lastT = 0L
    private val frameCb = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            if (P3xFx.queueDragging) {
                android.view.Choreographer.getInstance().postFrameCallbackDelayed(this, 50L)
                return
            }
            val t = frameTimeNanos / 1_000_000L
            val dt = if (lastT == 0L) 16L else (t - lastT).coerceIn(4L, 100L)
            lastT = t
            stepBars(dt / 45f)
            invalidateSelf()
            if (!animate && life == 0f) stop()
            else if (resting) android.view.Choreographer.getInstance().postFrameCallbackDelayed(this, 200L)
            else postFrame()
        }
    }

    private fun postFrame() {
        val c = android.view.Choreographer.getInstance()
        c.postFrameCallbackDelayed(frameCb, if (P3xOpt.on("opt_lite_ticks")) 50L else 28L)
    }

    init {
        P3xAccent.register(this)
    }

    private fun barCount(w: Int): Int {
        val barW = 7f * density
        val gap = 5f * density
        return ((w + gap) / (barW + gap)).toInt().coerceAtLeast(1)
    }

    private fun ensureBars(n: Int) {
        if (n == lastCount) return
        lastCount = n
        cur = FloatArray(n)
    }

    /** bass on the left, treble on the right: quick to rise, slower to fall */
    private fun stepBars(k: Float) {
        val on = animate && P3xSpectrum.playing?.invoke() != false
        if (!on || !P3xSpectrum.levels(bands)) bands.fill(0f)
        val up = 1f - 0.35f.toDouble().pow(k.toDouble()).toFloat()
        val down = 1f - 0.75f.toDouble().pow(k.toDouble()).toFloat()
        for (i in cur.indices) {
            val to = bands[i * bands.size / cur.size]
            cur[i] += (to - cur[i]) * if (to > cur[i]) up else down
        }
        life += ((if (on) 1f else 0f) - life) * down
        resting = !on && life < 0.02f && cur.all { it < 0.02f }
        if (resting) {
            life = 0f
            cur.fill(0f)
        }
    }

    private val clip = android.graphics.Path()

    override fun draw(canvas: Canvas) {
        clip.rewind()
        clip.addRoundRect(
            bounds.left + 6f * density, bounds.top + 2f * density,
            bounds.right - 6f * density, bounds.bottom - 2f * density,
            18f * density, 18f * density, android.graphics.Path.Direction.CW
        )
        val saved = canvas.save()
        canvas.clipPath(clip)
        p3xBody(canvas)
        canvas.restoreToCount(saved)
    }

    private fun p3xBody(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val accent = P3xAccent.color
        if (playing) {
            // AMOLED black band with accent bars
            paint.color = 0xFF000000.toInt()
            canvas.drawRect(b, paint)
        }
        if (selected) {
            paint.color = withAlpha(accent, 70)
            canvas.drawRect(b, paint)
        }
        if (playing) {
            val barW = 7f * density
            val gap = 5f * density
            val n = barCount(b.width())
            ensureBars(n)
            paint.color = withAlpha(accent, 150)
            val h = b.height().toFloat()
            for (i in 0 until n) {
                val bh = h * (0.10f * life + 0.88f * cur[i].coerceIn(0f, 1f))
                val l = b.left + i * (barW + gap)
                rect.set(l, b.bottom - bh, l + barW, b.bottom.toFloat())
                canvas.drawRoundRect(rect, barW / 2, barW / 2, paint)
            }
        }
    }

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun start() {
        if (running || !playing) return
        running = true
        lastT = 0L
        postFrame()
    }

    override fun stop() {
        running = false
        lastT = 0L
        android.view.Choreographer.getInstance().removeFrameCallback(frameCb)
    }

    override fun isRunning() = running

    // views call this when they are detached or hidden: never keep timers running off screen
    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (!visible) stop() else if (animate) start()
        return changed
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

interface P3xRefreshable {
    fun p3xRefresh()
}

/** Multi-select state shared by every song list. */
object P3xSelection {
    val items = LinkedHashMap<String, androidx.media3.common.MediaItem>()
    private val adapters = ArrayList<java.lang.ref.WeakReference<P3xRefreshable>>()
    var onChanged: (() -> Unit)? = null

    fun register(a: P3xRefreshable) {
        adapters.removeAll { it.get() == null }
        if (adapters.none { it.get() === a }) adapters.add(java.lang.ref.WeakReference(a))
    }

    fun has(id: String) = items.containsKey(id)

    fun toggle(item: androidx.media3.common.MediaItem) {
        if (items.remove(item.mediaId) == null) items[item.mediaId] = item
        changed()
    }

    fun setAll(list: List<androidx.media3.common.MediaItem>) {
        list.forEach { items[it.mediaId] = it }
        changed()
    }

    fun clear() {
        if (items.isEmpty()) return
        items.clear()
        changed()
    }

    private fun changed() {
        adapters.removeAll { it.get() == null }
        adapters.forEach { it.get()?.p3xRefresh() }
        onChanged?.invoke()
    }
}

/** Draws [src] scaled to fill the bounds (center crop), like an ImageView would. */
class P3xCropDrawable(private val src: Drawable) : Drawable() {
    override fun draw(canvas: Canvas) {
        val b = bounds
        val sw = src.intrinsicWidth
        val sh = src.intrinsicHeight
        if (b.isEmpty || sw <= 0 || sh <= 0) return
        val scale = Math.max(b.width().toFloat() / sw, b.height().toFloat() / sh)
        canvas.save()
        canvas.clipRect(b)
        canvas.translate(
            b.left + (b.width() - sw * scale) / 2f,
            b.top + (b.height() - sh * scale) / 2f
        )
        canvas.scale(scale, scale)
        src.setBounds(0, 0, sw, sh)
        src.draw(canvas)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * Queue sheet background: a live mirror of the player's blurred cover. It draws exactly what the
 * player draws (same crossfade, same duration, same dim), so it can never transition on its own.
 */
class P3xLiveBackground(private val source: () -> Drawable?) : Drawable() {
    private val paint = Paint()

    init {
        P3xBgBus.register(this)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        paint.color = 0xFF000000.toInt()
        canvas.drawRect(b, paint)
        val d = source()
        if (d != null) {
            val sw = d.intrinsicWidth
            val sh = d.intrinsicHeight
            if (sw > 0 && sh > 0) {
                val scale = Math.max(b.width().toFloat() / sw, b.height().toFloat() / sh)
                canvas.save()
                canvas.clipRect(b)
                canvas.translate(
                    b.left + (b.width() - sw * scale) / 2f,
                    b.top + (b.height() - sh * scale) / 2f
                )
                canvas.scale(scale, scale)
                d.setBounds(0, 0, sw, sh)
                d.draw(canvas)
                canvas.restore()
            }
            // (the dim is already inside the mirrored picture)
        }
        // keep following the player's fade frame by frame while it runs
        if ((source() as? P3xMixDrawable)?.let { it.mix < 1f } == true) invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
