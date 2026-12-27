package org.akanework.gramophone.logic

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.Player
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** "Are you sure?" before a removal, and an Undo pill after it. */
object P3xUndo {
    private var bar: java.lang.ref.WeakReference<View>? = null

    fun confirm(
        a: Context, message: String, no: () -> Unit = {}, action: String = "Remove",
        yes: () -> Unit
    ) {
        MaterialAlertDialogBuilder(a)
            .setMessage(message)
            .setPositiveButton(action) { _, _ -> yes() }
            .setNegativeButton(android.R.string.cancel) { _, _ -> no() }
            .setOnCancelListener { no() }
            .show()
    }

    fun offer(a: Activity, message: String, undo: () -> Unit) {
        val root = a.window.decorView as ViewGroup
        bar?.get()?.let { root.removeView(it) }
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val pill = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            elevation = 16 * d
            setPadding(dp(20), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.BLACK); cornerRadius = 28 * d
                setStroke(dp(1), 0x33FFFFFF)
            }
        }
        pill.addView(TextView(a).apply { text = message; textSize = 15f; setTextColor(Color.WHITE) })
        pill.addView(TextView(a).apply {
            text = "UNDO"
            textSize = 15f
            setTextColor(P3xAccent.color)
            setPadding(dp(20), dp(14), dp(14), dp(14))
            setOnClickListener {
                root.removeView(pill)
                undo()
            }
        })
        root.addView(pill, FrameLayout.LayoutParams(-2, -2,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(120) })
        bar = java.lang.ref.WeakReference(pill)
        pill.postDelayed({ root.removeView(pill) }, 6000L)
    }

    /** Long press on play: empty the queue, but ask first and allow taking it back. */
    fun clearQueue(a: Activity, p: Player, clear: () -> Unit) {
        if (p.mediaItemCount == 0) return
        confirm(a, "Stop and empty the queue?") {
            val items = (0 until p.mediaItemCount).map { p.getMediaItemAt(it) }
            val index = p.currentMediaItemIndex
            val position = p.currentPosition
            clear()
            offer(a, "Queue emptied") {
                p.setMediaItems(items, index, position)
                p.prepare()
            }
        }
    }
}
