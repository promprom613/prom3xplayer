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
 * Floating pill with the current lyric line, shown above the mini player in the songs list.
 * Lines change with a fade and a short slide up. It never changes visibility (only alpha), so it
 * cannot trigger layout transitions, and it never takes touches.
 */
class LyricPopup @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    private val d = resources.displayMetrics.density
    private val tv = TextView(context)
    private var sheet: View? = null
    private var wantShown = false
    private var base = 0f // 0..1, follows "is there a line to show"
    private var factor = 1f // 0..1, follows the player sheet (1 = mini player, 0 = opened)
    private var baseAnim: ValueAnimator? = null

    private val sheetCb = object : BottomSheetBehavior.BottomSheetCallback() {
        override fun onStateChanged(bottomSheet: View, newState: Int) {
            when (newState) {
                BottomSheetBehavior.STATE_COLLAPSED -> factor = 1f
                BottomSheetBehavior.STATE_DRAGGING, BottomSheetBehavior.STATE_SETTLING -> {}
                else -> factor = 0f
            }
            place()
            applyAlpha()
        }

        override fun onSlide(bottomSheet: View, slideOffset: Float) {
            factor = if (slideOffset < -0.01f) 0f else (1f - slideOffset * 4f).coerceIn(0f, 1f)
            place()
            applyAlpha()
        }
    }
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
        val s = (parent as? View)?.findViewById<View>(R.id.player_layout)
        sheet = s
        if (s != null) {
            s.addOnLayoutChangeListener(sheetLayout)
            try {
                val bh = BottomSheetBehavior.from(s)
                bh.addBottomSheetCallback(sheetCb)
                factor = if (bh.state == BottomSheetBehavior.STATE_COLLAPSED) 1f else 0f
            } catch (_: Throwable) {
            }
        }
        post { refresh() }
    }

    override fun onDetachedFromWindow() {
        if (P3xLyricBus.onChange === listener) P3xLyricBus.onChange = null
        sheet?.let {
            it.removeOnLayoutChangeListener(sheetLayout)
            try {
                BottomSheetBehavior.from(it).removeBottomSheetCallback(sheetCb)
            } catch (_: Throwable) {
            }
        }
        sheet = null
        super.onDetachedFromWindow()
    }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        place()
    }

    /** Sits right above the mini player. Only the position is set here, never the alpha. */
    private fun place() {
        val s = sheet ?: return
        val y = (s.top - measuredHeight - 10 * d).coerceAtLeast(0f)
        if (translationY != y) translationY = y
    }

    private fun applyAlpha() {
        val a = base * factor
        if (alpha != a) alpha = a
    }

    private fun setWanted(show: Boolean) {
        if (show == wantShown) return
        wantShown = show
        baseAnim?.cancel()
        val anim = ValueAnimator.ofFloat(base, if (show) 1f else 0f)
        anim.duration = P3xAnim.ms(220)
        anim.addUpdateListener {
            base = it.animatedValue as Float
            applyAlpha()
        }
        baseAnim = anim
        anim.p3xStart(220)
    }

    private fun refresh() {
        val t = P3xLyricBus.line
        val show = P3xLyricBus.hostOn && t.isNotEmpty() && !P3xOpt.on("opt_no_lyric_popup")
        if (show && t != tv.text.toString()) swapText(t)
        setWanted(show)
    }

    /** Old line slides up and fades out, the new one rises in from below. */
    private fun swapText(t: String) {
        tv.p3xCancel()
        val dy = 8 * d
        if (tv.text.isNullOrEmpty() || alpha < 0.05f) {
            tv.text = t
            tv.alpha = 1f
            tv.translationY = 0f
            return
        }
        tv.p3xAnimate().alpha(0f).translationY(-dy).setDuration(130).withEndAction {
            tv.text = t
            tv.translationY = dy
            tv.p3xAnimate().alpha(1f).translationY(0f).setDuration(220).start()
        }.start()
    }
}
