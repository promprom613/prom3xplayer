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

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** the removal still waiting for its Undo time to run out */
    private var pending: Runnable? = null
    private var timeout: Runnable? = null

    private fun fade(v: View, to: Float, end: () -> Unit = {}) {
        P3xAnim.cancel(v.tag as? android.animation.ValueAnimator)
        val anim = android.animation.ValueAnimator.ofFloat(v.alpha, to)
        v.tag = anim
        anim.duration = P3xAnim.ms(500L)
        anim.addUpdateListener {
            v.alpha = it.animatedValue as Float
            if (v.alpha == to) end()
        }
        P3xAnim.start(anim, 500L)
    }

    private fun dismiss(v: View) {
        v.isClickable = false
        fade(v, 0f) { v.post { (v.parent as? ViewGroup)?.removeView(v) } }
    }

    /** Runs what is still waiting, e.g. because a newer removal takes over the pill. */
    private fun flush() {
        timeout?.let { main.removeCallbacks(it) }
        val run = pending
        pending = null
        run?.run()
    }

    fun offer(a: Activity, message: String, undo: () -> Unit) =
        offer(a.window.decorView as ViewGroup, message, undo)

    /** [commit] is the part that can't be taken back: it only runs when Undo was not tapped. */
    fun offer(root: ViewGroup, message: String, undo: () -> Unit, commit: (() -> Unit)? = null) {
        flush()
        bar?.get()?.let { dismiss(it) }
        val a = root.context
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val pill = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            elevation = 16 * d
            alpha = 0f
            setPadding(dp(20), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.BLACK); cornerRadius = 28 * d
                setStroke(dp(1), 0x33FFFFFF)
            }
        }
        pill.addView(TextView(a).apply { text = message; textSize = 15f; setTextColor(Color.WHITE) })
        var used = false
        pill.addView(TextView(a).apply {
            text = "UNDO"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(20), dp(14), dp(14), dp(14))
            setOnClickListener {
                if (used) return@setOnClickListener
                used = true
                timeout?.let { main.removeCallbacks(it) }
                pending = null
                dismiss(pill)
                undo()
            }
        })
        root.addView(pill, FrameLayout.LayoutParams(-2, -2,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(170) })
        fade(pill, 1f)
        bar = java.lang.ref.WeakReference(pill)
        pending = commit?.let { c -> Runnable { used = true; c() } }
        val out = Runnable { dismiss(pill); flush() }
        timeout = out
        main.postDelayed(out, 6000L)
    }

    /**
     * Deleting files can't be undone, so the songs are only hidden at first and really
     * deleted once the Undo time is over.
     */
    fun delete(a: Activity, ids: List<String>, message: String, commit: () -> Unit) {
        val app = a.applicationContext
        val fresh = ids.filterNot { P3xHidden.isHidden(app, it) }
        if (fresh.isNotEmpty()) P3xHidden.hide(app, fresh)
        offer(a.window.decorView as ViewGroup, message, {
            if (fresh.isNotEmpty()) P3xHidden.unhide(app, fresh)
        }) {
            commit()
            // shows them again if the delete was refused
            if (fresh.isNotEmpty()) main.postDelayed({ P3xHidden.unhide(app, fresh) }, 5000L)
        }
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
