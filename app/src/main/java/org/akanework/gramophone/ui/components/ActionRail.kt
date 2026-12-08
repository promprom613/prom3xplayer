package org.akanework.gramophone.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.TooltipCompat
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.P3xRailActions

/** Second floating pill under the tab rail: sort, search and menu of the library header. */
class ActionRail @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val d = resources.displayMetrics.density

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val p = (6 * d).toInt()
        setPadding(p, p, p, p)
        background = GradientDrawable().apply {
            setColor(0xC7101010.toInt())
            cornerRadius = 200 * d
            setStroke((1 * d).toInt().coerceAtLeast(1), 0x26FFFFFF)
        }
        add(R.drawable.ic_sort, context.getString(R.string.sort), P3xRailActions.SORT)
        add(R.drawable.ic_search, context.getString(R.string.search), P3xRailActions.SEARCH)
        add(R.drawable.ic_more_vert_alt, "More", P3xRailActions.MORE)
    }

    private fun add(icon: Int, label: String, kind: Int) {
        val pad = (4 * d).toInt()
        val b = ImageView(context).apply {
            setImageResource(icon)
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
            imageTintList = ColorStateList.valueOf(0xFFC8C8C8.toInt())
            contentDescription = label
            TooltipCompat.setTooltipText(this, label)
            isClickable = true
            setBackgroundResource(R.drawable.bg_flat_ripple)
            setOnClickListener { P3xRailActions.fire(kind, this) }
        }
        addView(b, LayoutParams((40 * d).toInt(), (40 * d).toInt()))
    }
}
