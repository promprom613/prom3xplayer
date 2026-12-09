package org.akanework.gramophone.logic

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.view.animation.PathInterpolator
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton

/** ONE duration (stock 1x ms, goes through P3xAnim) for the play/pause and the repeat button. */
const val P3X_BTN_MS = 250L

private val BTN_EASE = PathInterpolator(0.3f, 0f, 0f, 1f)

/**
 * Smooth icon swap: the old icon shrinks and fades out while the new one grows and fades in,
 * no overshoot. Stays in place as the button's icon afterwards, so the next swap starts from it.
 */
class P3xIconMorph(from: Drawable?, val to: Drawable) : Drawable(), Drawable.Callback {
    private var from: Drawable? = from
    private var t = if (from == null) 1f else 0f
    private var anim: ValueAnimator? = null
    private var tint: ColorStateList? = null
    private var tintMode: PorterDuff.Mode? = null

    init {
        this.from?.callback = this
        to.callback = this
    }

    fun start() {
        anim?.cancel()
        if (from == null) {
            t = 1f
            invalidateSelf()
            return
        }
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = P3xAnim.ms(P3X_BTN_MS)
        a.addUpdateListener {
            t = it.animatedValue as Float
            invalidateSelf()
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            private var canceled = false
            override fun onAnimationCancel(animation: android.animation.Animator) {
                canceled = true
            }

            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (canceled) return
                t = 1f
                from?.callback = null
                from = null
                invalidateSelf()
            }
        })
        anim = a
        a.p3xStart(P3X_BTN_MS)
    }

    /** What the icon shows once the swap is done. */
    fun target(): Drawable = to

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val e = BTN_EASE.getInterpolation(t)
        val f = from
        if (f != null && e < 1f) {
            // old icon: gone by 60%
            val a = (1f - e / 0.6f).coerceIn(0f, 1f)
            if (a > 0f) drawScaled(canvas, f, 1f - 0.45f * (e / 0.6f).coerceIn(0f, 1f), a)
        }
        // new icon: arrives from 30%
        val a2 = ((e - 0.3f) / 0.7f).coerceIn(0f, 1f)
        if (e >= 1f) {
            drawScaled(canvas, to, 1f, 1f)
        } else if (a2 > 0f) {
            drawScaled(canvas, to, 0.55f + 0.45f * a2, a2)
        }
    }

    private fun drawScaled(c: Canvas, d: Drawable, s: Float, a: Float) {
        d.alpha = (255 * a).toInt().coerceIn(0, 255)
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        c.save()
        c.scale(s, s, cx, cy)
        d.draw(c)
        c.restore()
    }

    override fun onBoundsChange(b: android.graphics.Rect) {
        from?.bounds = b
        to.bounds = b
    }

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val a = from?.setState(state) ?: false
        val b = to.setState(state)
        return a || b
    }

    override fun setTintList(tint: ColorStateList?) {
        this.tint = tint
        from?.setTintList(tint)
        to.setTintList(tint)
        invalidateSelf()
    }

    override fun setTintMode(mode: PorterDuff.Mode?) {
        tintMode = mode
        if (mode != null) {
            from?.setTintMode(mode)
            to.setTintMode(mode)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {
        from?.colorFilter = cf
        to.colorFilter = cf
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth() = to.intrinsicWidth
    override fun getIntrinsicHeight() = to.intrinsicHeight

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()
    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) =
        scheduleSelf(what, `when`)

    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)
}

/**
 * Swaps the icon of a toggle button (play/pause, repeat/repeat one) with the one shared
 * animation. [animate] false (first bind) just sets it.
 */
fun MaterialButton.p3xSwapIcon(newIcon: Drawable?, animate: Boolean = true) {
    if (newIcon == null) {
        icon = null
        return
    }
    val cur = icon
    val from = (cur as? P3xIconMorph)?.target() ?: cur
    val shown = isShown && width > 0
    val morph = P3xIconMorph(if (animate && shown) from else null, newIcon)
    icon = morph
    morph.start()
}

/** Tint of a state-list icon button from [from] to [to] over the shared duration. */
fun MaterialButton.p3xBlendTint(from: Int, to: Int, restore: ColorStateList?) {
    (getTag(org.akanework.gramophone.R.id.p3x_btn_tint) as? ValueAnimator)?.cancel()
    if (!isShown) {
        iconTint = restore
        return
    }
    val a = ValueAnimator.ofFloat(0f, 1f)
    a.duration = P3xAnim.ms(P3X_BTN_MS)
    a.interpolator = BTN_EASE
    var canceled = false
    a.addUpdateListener {
        iconTint = ColorStateList.valueOf(ColorUtils.blendARGB(from, to, it.animatedValue as Float))
    }
    a.addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationCancel(animation: android.animation.Animator) {
            canceled = true
        }

        override fun onAnimationEnd(animation: android.animation.Animator) {
            if (!canceled) iconTint = restore
            setTag(org.akanework.gramophone.R.id.p3x_btn_tint, null)
        }
    })
    iconTint = ColorStateList.valueOf(from)
    setTag(org.akanework.gramophone.R.id.p3x_btn_tint, a)
    a.p3xStart(P3X_BTN_MS)
}
