package org.akanework.gramophone.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.ListPreference
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The seek bar style picker: a dialog where every row shows the style name and a small live
 * preview of the bar (same drawable the player uses, at 45%, playing).
 * The class name ends in "ListPreference" on purpose: the tutorial treats it as a list.
 */
class P3xSeekStyleListPreference(context: Context, attrs: AttributeSet?) :
    ListPreference(context, attrs) {

    override fun onClick() {
        val names = entries ?: return
        val vals = entryValues ?: return
        val ctx = context
        val accent = MaterialColors.getColor(
            ctx, com.google.android.material.R.attr.colorPrimary, 0xFFB388FF.toInt()
        )
        val onSurface = MaterialColors.getColor(
            ctx, com.google.android.material.R.attr.colorOnSurface, Color.WHITE
        )
        val d = ctx.resources.displayMetrics.density
        val sel = findIndexOfValue(value)
        val adapter = object : ArrayAdapter<CharSequence>(
            ctx, android.R.layout.simple_list_item_1, names
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = LinearLayout(ctx)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding((24 * d).toInt(), (6 * d).toInt(), (20 * d).toInt(), (6 * d).toInt())
                val t = TextView(ctx)
                t.text = names[position]
                t.textSize = 15f
                t.setTextColor(if (position == sel) accent else onSurface)
                t.typeface = if (position == sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
                val style = vals[position].toString().toIntOrNull() ?: 0
                val pv = Preview(ctx, style, accent, d)
                row.addView(pv, LinearLayout.LayoutParams(0, (44 * d).toInt(), 3f))
                return row
            }
        }
        val dlg = MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setAdapter(adapter) { dialog, which ->
                val v = vals[which].toString()
                if (callChangeListener(v)) value = v
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        if (sel > 0) dlg.listView?.setSelection(sel)
    }

    private class Preview(ctx: Context, style: Int, color: Int, private val d: Float) : View(ctx) {
        private val dr = P3xSeekDrawable(d, style)

        init {
            dr.setTintList(ColorStateList.valueOf(color))
            dr.level = 4500
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            dr.callback = this
            dr.playing = true
        }

        override fun onDetachedFromWindow() {
            dr.callback = null
            super.onDetachedFromWindow()
        }

        override fun verifyDrawable(who: Drawable) = who === dr || super.verifyDrawable(who)

        override fun onDraw(canvas: Canvas) {
            val pad = (10 * d).toInt()
            dr.setBounds(pad, 0, width - pad, height)
            dr.draw(canvas)
        }
    }
}
