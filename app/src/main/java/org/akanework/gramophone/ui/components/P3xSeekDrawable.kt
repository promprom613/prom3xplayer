package org.akanework.gramophone.ui.components

import org.akanework.gramophone.logic.P3xFx

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.ColorUtils
import org.akanework.gramophone.logic.P3xOpt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * One drawable, fifteen looks for the player seek bar (one per family of the design sheet).
 * It is the progress drawable of a plain SeekBar, so touch, accessibility and the player's
 * listeners keep working untouched. The accent color arrives through the SeekBar's progress
 * tint. Animated styles redraw about 30 times a second, only while the bar is on screen
 * (the Optimization switch "Still seek bar" turns that off).
 */
class P3xSeekDrawable(private val d: Float, style: Int) : Drawable() {
    companion object {
        const val COUNT = 15
        private val ANIMATED = setOf(3, 5, 11, 12)
    }

    var style: Int = style.coerceIn(0, COUNT - 1)
        set(v) {
            field = v.coerceIn(0, COUNT - 1)
            invalidateSelf()
            kick()
        }

    /** true while music plays or the bar is dragged: the bar is "alive", otherwise it calms down */
    var playing: Boolean = false
        set(v) {
            if (field == v) return
            field = v
            aliveTarget = if (v) 1f else 0f
            kick()
        }

    private var alive = 0f
    private var aliveTarget = 0f
    private var tk = 1f
    private var wave: FloatArray? = null
    private var waveMix = 0f
    private var waveTarget = 0f

    /** Real song waveform (160 peaks 0..1) for the Waveform style, or null to fade back to the fake one. */
    fun setWave(w: FloatArray?) {
        if (w != null) wave = w
        waveTarget = if (w != null) 1f else 0f
        invalidateSelf()
        kick()
    }

    /** "you left off here": 0..1 along the bar, or -1 */
    var mark = -1f
        set(v) {
            if (field == v) return
            field = v
            invalidateSelf()
        }

    private var accent = 0xFFB388FF.toInt()
    private var frac = 0f
    private var press = 0f
    private var pressTarget = 0f
    private var now = 0L
    private var running = false

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private fun dp(v: Float) = v * d

    override fun getIntrinsicHeight() = (44 * d).toInt()
    override fun getIntrinsicWidth() = -1
    override fun isStateful() = true
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun setTintList(tint: ColorStateList?) {
        if (tint != null) {
            accent = tint.defaultColor
            invalidateSelf()
        }
    }

    override fun onLevelChange(level: Int): Boolean {
        frac = level / 10000f
        invalidateSelf()
        return true
    }

    override fun onStateChange(state: IntArray): Boolean {
        pressTarget = if (state.contains(android.R.attr.state_pressed)) 1f else 0f
        kick()
        return true
    }

    private fun animatedNow() = style in ANIMATED && alive > 0.02f && !P3xOpt.on("opt_still_seek")

    private fun needsTick() = animatedNow() || abs(press - pressTarget) > 0.01f ||
        abs(alive - aliveTarget) > 0.005f || abs(waveMix - waveTarget) > 0.005f

    private var lastTick = 0L

    /** per-frame easing factor [f] (tuned for 33 ms) made frame-rate independent */
    private fun rate(f: Float, k: Float): Float =
        1f - Math.pow((1f - f).toDouble(), k.toDouble()).toFloat()

    private val tick: Runnable = Runnable {
        running = false
        if (P3xFx.queueActive) {
            // covered by the queue: no redraws at all, just check again in a moment
            running = true
            android.view.Choreographer.getInstance().postFrameCallbackDelayed(frameCb, 120L)
            return@Runnable
        }
        val v = callback as? View
        if (v != null && v.isShown) {
            val t = SystemClock.uptimeMillis()
            val k = (t - lastTick).coerceIn(4L, 100L).toFloat() / 33f
            lastTick = t
            press += (pressTarget - press) * rate(0.3f, k)
            alive += (aliveTarget - alive) * rate(0.14f, k)
            if (abs(alive - aliveTarget) <= 0.005f) alive = aliveTarget
            waveMix += (waveTarget - waveMix) * rate(0.12f, k)
            if (abs(waveMix - waveTarget) <= 0.005f) waveMix = waveTarget
            invalidateSelf()
            if (needsTick()) {
                running = true
                schedule()
            }
        }
    }

    private val frameCb: android.view.Choreographer.FrameCallback =
        android.view.Choreographer.FrameCallback { tick.run() }

    /** every screen frame (90 Hz stays 90 Hz); the lite option halves it */
    private fun schedule() {
        val c = android.view.Choreographer.getInstance()
        if (P3xOpt.on("opt_lite_ticks")) c.postFrameCallbackDelayed(frameCb, 20L)
        else c.postFrameCallbackDelayed(frameCb, 28L)
    }

    private fun kick() {
        if (running || !needsTick()) return
        running = true
        lastTick = SystemClock.uptimeMillis() - 16L
        schedule()
    }

    private fun faint(a: Int = 70) = ColorUtils.setAlphaComponent(accent, a)

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0) return
        now = SystemClock.uptimeMillis()
        val cy = b.exactCenterY()
        val r = dp(9f)
        val left = b.left.toFloat()
        val right = b.right.toFloat()
        val w = right - left
        val x = left + r + frac * (w - 2 * r)
        tk = 0.45f + 0.55f * alive
        val grow = (1f + 0.35f * press) * (0.6f + 0.4f * alive)
        p.shader = null
        p.style = Paint.Style.FILL
        p.strokeCap = Paint.Cap.ROUND
        when (style) {
            0 -> minimal(c, left, right, cy, x, grow)
            1 -> modern(c, left, right, cy, x, grow)
            2 -> glass(c, left, right, cy, x, grow)
            3 -> animated(c, left, right, cy, x, grow)
            4 -> waveform(c, left, right, cy, x)
            5 -> creative(c, left, right, cy, x, grow)
            6 -> segmented(c, left, right, cy, x)
            7 -> neumorphic(c, left, right, cy, x, grow)
            8 -> gradient(c, left, right, cy, x, grow)
            9 -> heavy(c, left, right, cy, x, grow)
            10 -> retro(c, left, right, cy, x, grow)
            11 -> experimental(c, left, right, cy, x)
            12 -> electric(c, left, right, cy, x, grow)
            13 -> compact(c, left, right, cy, x, grow)
            else -> extra(c, left, right, cy, x, grow)
        }
        if (mark >= 0f) {
            val mx = left + r + mark * (w - 2 * r)
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = 0xFFFFFFFF.toInt()
            c.drawRoundRect(mx - dp(2.5f), cy - dp(14f), mx + dp(2.5f), cy + dp(14f), dp(2f), dp(2f), p)
        }
        kick()
    }

    private fun line(c: Canvas, x0: Float, x1: Float, y: Float, wd: Float, color: Int) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = wd * tk
        p.color = color
        c.drawLine(x0, y, x1, y, p)
        p.style = Paint.Style.FILL
    }

    private fun dot(c: Canvas, x: Float, y: Float, rad: Float, color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
        c.drawCircle(x, y, rad, p)
    }

    private fun minimal(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy, dp(3f), faint())
        line(c, l, x, cy, dp(3f), accent)
        dot(c, x, cy, dp(6f) * g, accent)
    }

    private fun modern(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy, dp(6f), faint(60))
        p.shader = LinearGradient(
            l, 0f, maxOf(x, l + 1f), 0f,
            ColorUtils.blendARGB(accent, 0xFF000000.toInt(), 0.35f), accent, Shader.TileMode.CLAMP
        )
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(6f)
        c.drawLine(l, cy, x, cy, p)
        p.shader = null
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            x, cy, dp(16f) * g, ColorUtils.setAlphaComponent(accent, 140),
            ColorUtils.setAlphaComponent(accent, 0), Shader.TileMode.CLAMP
        )
        c.drawCircle(x, cy, dp(16f) * g, p)
        p.shader = null
        dot(c, x, cy, dp(8.5f) * g, 0xFFFFFFFF.toInt())
        dot(c, x, cy, dp(4.5f) * g, accent)
    }

    private fun glass(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        val h = dp(14f)
        rect.set(l, cy - h / 2, r, cy + h / 2)
        p.color = 0x22FFFFFF
        c.drawRoundRect(rect, h / 2, h / 2, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(1f)
        p.color = 0x44FFFFFF
        c.drawRoundRect(rect, h / 2, h / 2, p)
        p.style = Paint.Style.FILL
        rect.set(l + dp(2f), cy - h / 2 + dp(2f), maxOf(x, l + h), cy + h / 2 - dp(2f))
        p.color = ColorUtils.setAlphaComponent(accent, 170)
        c.drawRoundRect(rect, h / 2, h / 2, p)
        dot(c, x, cy, dp(8f) * g, 0xF0FFFFFF.toInt())
        dot(c, x, cy, dp(4f) * g, ColorUtils.setAlphaComponent(accent, 200))
    }

    private fun animated(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy, dp(2.5f), faint(50))
        line(c, l, x, cy, dp(2.5f), accent)
        val tr = minOf(dp(70f), x - l)
        if (tr > 2f) {
            p.shader = LinearGradient(
                x - tr, 0f, x, 0f, ColorUtils.setAlphaComponent(accent, 0),
                ColorUtils.setAlphaComponent(accent, 200), Shader.TileMode.CLAMP
            )
            p.style = Paint.Style.STROKE
            p.strokeWidth = tk * dp(7f)
            c.drawLine(x - tr, cy, x, cy, p)
            p.shader = null
            p.style = Paint.Style.FILL
        }
        val pulse = 0.5f + 0.5f * sin(now / 260.0).toFloat()
        val glow = dp(13f + 5f * pulse) * g
        p.shader = RadialGradient(
            x, cy, glow, ColorUtils.setAlphaComponent(accent, 150),
            ColorUtils.setAlphaComponent(accent, 0), Shader.TileMode.CLAMP
        )
        c.drawCircle(x, cy, glow, p)
        p.shader = null
        dot(c, x, cy, dp(6f) * g, 0xFFFFFFFF.toInt())
    }

    private var bars = FloatArray(0)

    private fun waveform(c: Canvas, l: Float, r: Float, cy: Float, x: Float) {
        val step = dp(5f)
        val n = ((r - l) / step).toInt().coerceAtLeast(1)
        val maxH = dp(34f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(3f)
        if (bars.size < n * 4) bars = FloatArray(n * 4)
        var played = 0
        for (i in 0 until n) {
            val bx = l + step * i + step / 2
            val v = Math.sin(i * 12.9898) * 43758.5453
            val noise = (v - floor(v)).toFloat()
            val env = 0.55f + 0.45f * sin(i * 0.17f)
            val fakeH = maxH * (0.18f + 0.82f * (0.35f * noise + 0.65f * env * env)).coerceIn(0.15f, 1f)
            var h = fakeH
            val wv = wave
            if (wv != null && waveMix > 0f) {
                val real = maxH * (0.10f + 0.56f * wv[(i * wv.size / n).coerceIn(0, wv.size - 1)])
                h = fakeH + (real - fakeH) * waveMix
            }
            val flat = dp(3f)
            h = flat + (h - flat) * alive
            bars[i * 4] = bx
            bars[i * 4 + 1] = cy - h / 2
            bars[i * 4 + 2] = bx
            bars[i * 4 + 3] = cy + h / 2
            if (bx <= x) played = i + 1
        }
        p.color = accent
        c.drawLines(bars, 0, played * 4, p)
        p.color = faint(80)
        c.drawLines(bars, played * 4, (n - played) * 4, p)
        p.style = Paint.Style.FILL
        p.color = 0xFFFFFFFF.toInt()
        rect.set(x - dp(1f), cy - dp(18f) * (0.4f + 0.6f * alive), x + dp(1f), cy + dp(18f) * (0.4f + 0.6f * alive))
        c.drawRoundRect(rect, dp(1f), dp(1f), p)
    }

    private fun creative(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        val amp = dp(5f) * (0.2f + 0.8f * alive)
        val wl = dp(38f)
        val ph = (now / 700.0).toFloat()
        fun wave(to: Float, color: Int, wd: Float) {
            path.reset()
            var px = l
            path.moveTo(px, cy + amp * sin((px - l) / wl * 6.2832f + ph))
            while (px < to) {
                px = minOf(px + dp(3f), to)
                path.lineTo(px, cy + amp * sin((px - l) / wl * 6.2832f + ph))
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = wd * tk
            p.color = color
            c.drawPath(path, p)
            p.style = Paint.Style.FILL
        }
        wave(r, faint(60), dp(1.5f))
        wave(x, accent, dp(2.5f))
        val ty = cy + amp * sin((x - l) / wl * 6.2832f + ph)
        dot(c, x, ty, dp(7f) * g, 0xFFFFFFFF.toInt())
        dot(c, x, ty, dp(3.5f) * g, accent)
    }

    private fun segmented(c: Canvas, l: Float, r: Float, cy: Float, x: Float) {
        val seg = dp(14f)
        val gap = dp(4f)
        val n = ((r - l + gap) / (seg + gap)).toInt().coerceAtLeast(1)
        val sw = (r - l - gap * (n - 1)) / n
        val hh = dp(10f) * (0.4f + 0.6f * alive)
        for (i in 0 until n) {
            val sx = l + i * (sw + gap)
            rect.set(sx, cy - hh / 2, sx + sw, cy + hh / 2)
            p.color = when {
                sx + sw <= x -> accent
                sx <= x -> ColorUtils.blendARGB(faint(70), accent, ((x - sx) / sw).coerceIn(0f, 1f))
                else -> faint(60)
            }
            c.drawRoundRect(rect, dp(3f), dp(3f), p)
        }
    }

    private fun neumorphic(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        val h = dp(18f)
        rect.set(l, cy - h / 2, r, cy + h / 2)
        p.color = 0x66000000
        c.drawRoundRect(rect, h / 2, h / 2, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(1f)
        p.color = 0x1FFFFFFF
        c.drawRoundRect(rect, h / 2, h / 2, p)
        p.style = Paint.Style.FILL
        rect.set(l + dp(2f), cy - h / 2 + dp(2f), maxOf(x + dp(4f), l + h), cy + h / 2 - dp(2f))
        p.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom, ColorUtils.blendARGB(accent, 0xFFFFFFFF.toInt(), 0.25f),
            ColorUtils.blendARGB(accent, 0xFF000000.toInt(), 0.25f), Shader.TileMode.CLAMP
        )
        c.drawRoundRect(rect, h / 2, h / 2, p)
        p.shader = null
        dot(c, x, cy, dp(10f) * g, 0x33000000)
        dot(c, x, cy - dp(0.5f), dp(9f) * g, ColorUtils.blendARGB(accent, 0xFFFFFFFF.toInt(), 0.55f))
    }

    private fun gradient(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy, dp(6f), 0x33FFFFFF)
        p.shader = LinearGradient(
            l, 0f, r, 0f,
            intArrayOf(0xFF29B6F6.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF4081.toInt(), 0xFFFFB300.toInt()),
            null, Shader.TileMode.CLAMP
        )
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(6f)
        c.drawLine(l, cy, x, cy, p)
        p.shader = null
        p.style = Paint.Style.FILL
        dot(c, x, cy, dp(8f) * g, 0xFFFFFFFF.toInt())
    }

    private fun heavy(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy - dp(3f), dp(1f), 0x55FFFFFF)
        line(c, l, r, cy + dp(3f), dp(1f), 0x33FFFFFF)
        for (i in 0..10) {
            val tx = l + (r - l) * i / 10f
            line(c, tx, tx, cy - dp(6f), dp(1f), 0x33FFFFFF)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(2f)
        p.color = accent
        c.drawLine(l, cy, x, cy, p)
        p.style = Paint.Style.FILL
        dot(c, x, cy, dp(11f) * g, 0xFF1A1A1A.toInt())
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(2f)
        p.color = accent
        c.drawCircle(x, cy, dp(11f) * g, p)
        p.style = Paint.Style.FILL
        dot(c, x, cy, dp(6f) * g, accent)
        dot(c, x, cy, dp(2f) * g, 0xFFFFFFFF.toInt())
    }

    private fun retro(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        val s = dp(4f)
        val cols = ((r - l) / s).toInt()
        for (col in 0 until cols) {
            val px = l + col * s
            for (row in 0..2) {
                val py = cy - s * 1.5f + row * s
                val on = px + s <= x
                p.color = if (on) {
                    if ((col + row) % 2 == 0) accent else ColorUtils.blendARGB(accent, 0xFF000000.toInt(), 0.35f)
                } else if ((col + row) % 2 == 0) faint(55) else faint(25)
                c.drawRect(px, py, px + s, py + s, p)
            }
        }
        val half = dp(7f) * g
        p.color = 0xFFFFFFFF.toInt()
        c.drawRect(x - half, cy - half, x + half, cy + half, p)
        p.color = 0xFF000000.toInt()
        c.drawRect(x - half + s / 2, cy - half + s / 2, x + half - s / 2, cy + half - s / 2, p)
        p.color = accent
        c.drawRect(x - s / 2, cy - s / 2, x + s / 2, cy + s / 2, p)
    }

    private fun experimental(c: Canvas, l: Float, r: Float, cy: Float, x: Float) {
        val t = now / 600.0
        fun band(to: Float, color: Int) {
            path.reset()
            var px = l
            path.moveTo(px, cy)
            while (px <= to) {
                val k = (px - l) / dp(46f)
                val hh = (dp(6f) + dp(4f) * sin(k * 2.6f + t).toFloat()) * (0.35f + 0.65f * alive)
                path.lineTo(px, cy - hh)
                px += dp(3f)
            }
            var qx = px - dp(3f)
            while (qx >= l) {
                val k = (qx - l) / dp(46f)
                val hh = (dp(6f) + dp(4f) * cos(k * 2.1f - t * 1.3).toFloat()) * (0.35f + 0.65f * alive)
                path.lineTo(qx, cy + hh)
                qx -= dp(3f)
            }
            path.close()
            p.style = Paint.Style.FILL
            p.color = color
            c.drawPath(path, p)
        }
        band(r, faint(55))
        band(x, accent)
    }

    private fun electric(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, x, r, cy, dp(1.5f), faint(60))
        val seed = (now / 70).toInt()
        path.reset()
        path.moveTo(l, cy)
        var px = l
        var i = 0
        while (px < x) {
            px = minOf(px + dp(7f), x)
            val v = Math.sin((i + seed * 7) * 12.9898) * 43758.5453
            val n = (v - floor(v)).toFloat() - 0.5f
            val edge = if (px >= x) 0f else 1f
            path.lineTo(px, cy + n * dp(9f) * edge * alive)
            i++
        }
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = tk * dp(6f)
        p.color = ColorUtils.setAlphaComponent(accent, 60)
        c.drawPath(path, p)
        p.strokeWidth = tk * dp(1.8f)
        p.color = accent
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            x, cy, dp(13f) * g, ColorUtils.setAlphaComponent(accent, 160),
            ColorUtils.setAlphaComponent(accent, 0), Shader.TileMode.CLAMP
        )
        c.drawCircle(x, cy, dp(13f) * g, p)
        p.shader = null
        dot(c, x, cy, dp(4.5f) * g, 0xFFFFFFFF.toInt())
    }

    private fun compact(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        val step = dp(14f)
        val n = ((r - l) / step).toInt().coerceAtLeast(1)
        for (i in 0..n) {
            val dx = l + (r - l) * i / n
            dot(c, dx, cy, dp(2.2f), if (dx <= x) accent else faint(80))
        }
        val s = dp(7f) * g
        path.reset()
        path.moveTo(x, cy - s)
        path.lineTo(x + s, cy)
        path.lineTo(x, cy + s)
        path.lineTo(x - s, cy)
        path.close()
        p.style = Paint.Style.FILL
        p.color = 0xFF000000.toInt()
        c.drawPath(path, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(2f)
        p.color = accent
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private fun extra(c: Canvas, l: Float, r: Float, cy: Float, x: Float, g: Float) {
        line(c, l, r, cy, dp(4f), faint(60))
        p.shader = LinearGradient(
            l, 0f, maxOf(x, l + 1f), 0f, ColorUtils.blendARGB(accent, 0xFFFF4081.toInt(), 0.5f), accent,
            Shader.TileMode.CLAMP
        )
        p.style = Paint.Style.STROKE
        p.strokeWidth = tk * dp(4f)
        c.drawLine(l, cy, x, cy, p)
        p.shader = null
        p.style = Paint.Style.FILL
        val hw = dp(10f) * g
        val hh = dp(8f) * g
        rect.set(x - hw, cy - hh, x + hw, cy + hh)
        p.color = accent
        c.drawRoundRect(rect, hh, hh, p)
        p.color = 0xFF000000.toInt()
        val bw = dp(2.2f)
        rect.set(x - dp(3.4f), cy - dp(3.5f), x - dp(3.4f) + bw, cy + dp(3.5f))
        c.drawRoundRect(rect, bw / 2, bw / 2, p)
        rect.set(x + dp(1.2f), cy - dp(3.5f), x + dp(1.2f) + bw, cy + dp(3.5f))
        c.drawRoundRect(rect, bw / 2, bw / 2, p)
    }
}
