package org.akanework.gramophone.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.P3xAnim
import org.akanework.gramophone.logic.P3xLyricBus
import org.akanework.gramophone.logic.P3xOpt
import org.akanework.gramophone.logic.p3xAnimate
import org.akanework.gramophone.logic.p3xCancel
import org.akanework.gramophone.logic.p3xStart

/**
 * Floating pill with the current lyric line. It lives inside the library screen, so it exists
 * only there, and it is pinned to the collapsed mini player position: when the player sheet opens
 * it simply covers the pill. Fade in/out is debounced so a short gap between lines (or a song
 * change) never makes it blink. Only alpha changes, never visibility, and it takes no touches.
 */
class LyricPopup @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    private val d = resources.displayMetrics.density
    private val tv = TextView(context)
    private var sheet: View? = null
    private var wantShown = false
    private var anim: ValueAnimator? = null
    private val loc = IntArray(2)
    private val hideRunnable = Runnable { setWanted(false) }
    private val sheetLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
    private val listener: () -> Unit = { refresh() }

    init {
        isClickable = false
        isFocusable = false
        alpha = 0f
        elevation = 4 * d
        background = GradientDrawable().apply {
            setColor(0xC7101010.toInt())
            cornerRadius = 200 * d
            setStroke((1 * d).toInt().coerceAtLeast(1), 0x26FFFFFF)
        }
        tv.setTextColor(0xFFFFFFFF.toInt())
        tv.textSize = 14f
        tv.maxLines = 1
        tv.ellipsize = android.text.TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER
        tv.maxWidth = (resources.displayMetrics.widthPixels * 0.74f).toInt()
        addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
            setMargins((16 * d).toInt(), (9 * d).toInt(), (16 * d).toInt(), (9 * d).toInt())
        })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        P3xLyricBus.onChange = listener
        sheet = rootView.findViewById(R.id.player_layout)
        sheet?.addOnLayoutChangeListener(sheetLayout)
        post {
            place()
            refresh()
        }
    }

    override fun onDetachedFromWindow() {
        if (P3xLyricBus.onChange === listener) P3xLyricBus.onChange = null
        removeCallbacks(hideRunnable)
        sheet?.removeOnLayoutChangeListener(sheetLayout)
        sheet = null
        anim?.cancel()
        stretch?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        place()
    }

    /** Pinned right above the collapsed mini player, whatever the sheet is doing right now. */
    private fun place() {
        val s = sheet ?: return
        val sp = s.parent as? View ?: return
        val p = parent as? View ?: return
        val peek = try {
            BottomSheetBehavior.from(s).peekHeight
        } catch (_: Throwable) {
            return
        }
        if (peek <= 0) return
        sp.getLocationOnScreen(loc)
        val collapsedTop = loc[1] + sp.height - peek
        p.getLocationOnScreen(loc)
        val y = collapsedTop - measuredHeight - 10 * d - loc[1]
        if (translationY != y) translationY = y
    }

    private fun setWanted(show: Boolean) {
        if (show == wantShown) return
        wantShown = show
        anim?.cancel()
        val a = ValueAnimator.ofFloat(alpha, if (show) 1f else 0f)
        a.duration = P3xAnim.ms(220)
        a.addUpdateListener { alpha = it.animatedValue as Float }
        anim = a
        a.p3xStart(220)
    }

    private fun refresh() {
        val t = P3xLyricBus.line
        val show = P3xLyricBus.hostOn && t.isNotEmpty() && !P3xOpt.on("opt_no_lyric_popup")
        if (show) {
            removeCallbacks(hideRunnable)
            if (t != tv.text.toString()) swapText(t)
            setWanted(true)
        } else if (wantShown) {
            // wait a moment: a blank between two lines must not blink the pill
            removeCallbacks(hideRunnable)
            postDelayed(hideRunnable, 450)
        }
    }

    private var stretch: ValueAnimator? = null

    private fun settleText(t: String) {
        stretch?.cancel()
        layoutParams?.let { it.width = LayoutParams.WRAP_CONTENT; layoutParams = it }
        (tv.layoutParams as? LayoutParams)?.let { it.width = LayoutParams.WRAP_CONTENT; tv.layoutParams = it }
        tv.text = t
    }

    /**
     * Old line slides up and fades out, then the pill stretches to the width of the new line
     * while the new text rises in from below.
     */
    private fun swapText(t: String) {
        tv.p3xCancel()
        stretch?.cancel()
        val dy = 8 * d
        if (tv.text.isNullOrEmpty() || alpha < 0.05f || width <= 0) {
            settleText(t)
            tv.alpha = 1f
            tv.translationY = 0f
            return
        }
        val oldW = width
        tv.p3xAnimate().alpha(0f).translationY(-dy).setDuration(120).withEndAction {
            tv.text = t
            tv.measure(
                MeasureSpec.makeMeasureSpec(tv.maxWidth, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            )
            val tw = tv.measuredWidth
            val newW = tw + (32 * d).toInt()
            val plp = layoutParams
            val tlp = tv.layoutParams as? LayoutParams
            if (plp == null || tlp == null || oldW == newW) {
                settleText(t)
            } else {
                tlp.width = tw
                tv.layoutParams = tlp
                val a = ValueAnimator.ofInt(oldW, newW)
                a.duration = P3xAnim.ms(320)
                a.interpolator = android.view.animation.DecelerateInterpolator(1.6f)
                a.addUpdateListener {
                    plp.width = it.animatedValue as Int
                    layoutParams = plp
                }
                a.addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(an: android.animation.Animator) = settleText(t)
                })
                stretch = a
                a.p3xStart(320)
            }
            tv.translationY = dy
            tv.p3xAnimate().alpha(1f).translationY(0f).setDuration(260).start()
        }.start()
    }
}
