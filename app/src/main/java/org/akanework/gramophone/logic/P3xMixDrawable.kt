package org.akanework.gramophone.logic

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Direct crossfade between two drawables (no black dip). [mix] 0 = all [from], 1 = all [to]. */
class P3xMixDrawable(val from: Drawable?, val to: Drawable) : Drawable() {
    var mix = 0f
        set(v) {
            field = v
            invalidateSelf()
        }

    override fun getIntrinsicWidth() = to.intrinsicWidth
    override fun getIntrinsicHeight() = to.intrinsicHeight

    private val bmpPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        // cheap path (two plain bitmaps): no offscreen full-screen layer, just alpha on the paint
        val tb = (to as? android.graphics.drawable.BitmapDrawable)?.bitmap
        val fb = (from as? android.graphics.drawable.BitmapDrawable)?.bitmap
        if (tb != null && (from == null || fb != null)) {
            if (fb != null) {
                bmpPaint.alpha = 255
                canvas.drawBitmap(fb, null, b, bmpPaint)
            }
            val a2 = (mix.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            if (a2 > 0) {
                bmpPaint.alpha = a2
                canvas.drawBitmap(tb, null, b, bmpPaint)
            }
            return
        }
        from?.let {
            it.setBounds(b)
            it.draw(canvas)
        }
        val a = (mix.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        if (a <= 0) return
        val sc = if (a < 255) canvas.saveLayerAlpha(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), a
        ) else canvas.save()
        to.setBounds(b)
        to.draw(canvas)
        canvas.restoreToCount(sc)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Backgrounds that mirror the player's blurred cover get poked when it starts changing. */
object P3xBgBus {
    private val list = ArrayList<java.lang.ref.WeakReference<Drawable>>()

    fun register(d: Drawable) {
        synchronized(list) {
            list.removeAll { it.get() == null }
            if (list.none { it.get() === d }) list.add(java.lang.ref.WeakReference(d))
        }
    }

    fun kick() {
        val live = synchronized(list) {
            list.removeAll { it.get() == null }
            list.mapNotNull { it.get() }
        }
        live.forEach { it.invalidateSelf() }
    }
}

/**
 * The cover background and the accent colors of one song change must start on the same frame.
 * Each side announces itself with the cover key and waits (at most [MAX_WAIT] ms) for the other.
 */
object P3xSync {
    const val MAX_WAIT = 250L

    @Volatile
    var colKey: String? = null // colors for this cover are ready to animate

    @Volatile
    var bgKey: String? = null // the background change for this cover has started

    private var burstKey: String? = null
    private var burstAt = 0L
    private var burstFlag = false

    /**
     * True when this song change follows the one before it within 1.5 s (fast swiping): the
     * background and the accent colors then snap instead of fading. Same answer for the colors
     * and the background of one song.
     */
    @Synchronized
    fun burstFor(key: String): Boolean {
        if (key.isEmpty()) return false
        if (key == burstKey) return burstFlag
        val now = android.os.SystemClock.uptimeMillis()
        burstFlag = now - burstAt < 1500L
        burstAt = now
        burstKey = key
        return burstFlag
    }
}

/** Floating donut (circle with a hole) in the live accent color. */
class P3xRingDrawable(private val density: Float) : Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
    }

    init {
        P3xAccent.register(this)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val size = minOf(b.width(), b.height()).toFloat()
        val sw = size * 0.17f
        paint.strokeWidth = sw
        paint.color = (P3xAccent.color and 0x00FFFFFF) or (0xE6 shl 24)
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), size / 2f - sw / 2f - density, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Heavy continuous animations pause while the queue overlay is moving or open on top of them. */
object P3xFx {
    @Volatile
    var queueActive = false // queue gesture running or queue open: the player underneath sleeps

    @Volatile
    var queueDragging = false // the queue is moving right now: its own animations sleep too
}
