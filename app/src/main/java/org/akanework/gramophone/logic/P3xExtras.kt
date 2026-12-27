package org.akanework.gramophone.logic

import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.MainActivity
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Is the finger on this view? Compares screen coordinates on both sides: getGlobalVisibleRect is
 * window based and is off by the cutout / status bar when the window starts below it.
 */
fun View.p3xUnder(ev: MotionEvent, slack: Float = 0f): Boolean {
    if (!isShown) return false
    val p = IntArray(2)
    getLocationOnScreen(p)
    return ev.rawX >= p[0] - slack && ev.rawX < p[0] + width * scaleX + slack &&
            ev.rawY >= p[1] - slack && ev.rawY < p[1] + height * scaleY + slack
}

private fun p3xPopup(a: MainActivity, build: (LinearLayout, Dialog) -> Unit) {
    val d = a.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()
    val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
    dialog.window?.setDimAmount(0.6f)
    val box = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(18), dp(22), dp(12))
    }
    build(box, dialog)
    val panel = ScrollView(a).apply {
        isClickable = true
        background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
        clipToOutline = true
        addView(box, ViewGroup.LayoutParams(-1, -2))
    }
    val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
    val width = minOf(a.resources.displayMetrics.widthPixels - dp(48), dp(420))
    root.addView(panel, FrameLayout.LayoutParams(width, -2, Gravity.CENTER).apply {
        setMargins(0, dp(24), 0, dp(24))
    })
    dialog.setContentView(root)
    dialog.show()
}

private fun LinearLayout.p3xLine(s: String, size: Float = 16f, color: Int = Color.WHITE,
                                 click: (() -> Unit)? = null): TextView {
    val d = resources.displayMetrics.density
    return TextView(context).also {
        it.text = s
        it.textSize = size
        it.setTextColor(color)
        it.setPadding(0, (11 * d).toInt(), 0, (11 * d).toInt())
        if (click != null) it.setOnClickListener { click() }
        addView(it)
    }
}

/** Playback speed 0.2x to 3.0x, applied while the slider moves. Pitch is left alone. */
object P3xSpeed {
    fun show(a: MainActivity) {
        val player = a.getPlayer() ?: return
        p3xPopup(a) { box, _ ->
            val label = box.p3xLine("", 20f)
            fun show(v: Float) { label.text = "Speed %.2f×".format(v) }
            val bar = SeekBar(a).apply { max = 56 } // steps of 0.05
            fun place(v: Float) { bar.progress = ((v - 0.2f) / 0.05f).roundToInt().coerceIn(0, 56) }
            place(player.playbackParameters.speed)
            show(player.playbackParameters.speed)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = (4 + p) / 20f
                    player.setPlaybackSpeed(v)
                    show(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            box.addView(bar, LinearLayout.LayoutParams(-1, -2))
            box.p3xLine("Reset to 1.0×", color = 0xFF81C995.toInt()) {
                player.setPlaybackSpeed(1f)
                place(1f)
                show(1f)
            }
        }
    }
}

/** "Add to queue" asks which queue. */
object P3xQueues {
    fun hint(a: MainActivity) = p3xPopup(a) { box, dialog ->
        box.p3xLine("No second queue yet", 18f)
        box.p3xLine("Select songs, then ⋮ > Add to queue > New queue") { dialog.dismiss() }
    }

    fun add(a: MainActivity, items: List<MediaItem>) {
        val player = a.getPlayer() ?: return
        val service = GramophonePlaybackService.instanceForWidgetAndLyricsOnly
        if (items.isEmpty()) return
        if (service == null || player.mediaItemCount == 0) {
            player.addMediaItems(items)
            return
        }
        val list = items.toList()
        p3xPopup(a) { box, dialog ->
            box.p3xLine("Add ${list.size} to", 18f)
            box.p3xLine("Current queue") { player.addMediaItems(list); dialog.dismiss() }
            for ((id, name) in service.p3xQueueNames()) {
                box.p3xLine(name) { service.p3xAddToQueue(id, list); dialog.dismiss() }
            }
            box.p3xLine("+ New queue", color = 0xFF81C995.toInt()) {
                service.p3xAddToQueue(-1L, list)
                dialog.dismiss()
            }
        }
    }
}

/**
 * Long press, then drag sideways: scrubs through the song. The full width of [host] is the whole
 * song. Feed it every touch event before the normal dispatch.
 */
class P3xScrub(
    private val host: View,
    private val allowed: (MotionEvent) -> Boolean,
    private val position: () -> Pair<Long, Long>?,
    private val preview: (Long, Long) -> Unit,
    private val done: (Long?) -> Unit,
) {
    private val slop = ViewConfiguration.get(host.context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var start = 0L
    private var length = 0L
    private var target = 0L
    private var cancelChildren: (() -> Unit)? = null
    var active = false
        private set

    private val begin = Runnable {
        val p = position() ?: return@Runnable
        if (p.second <= 0L) return@Runnable
        active = true
        start = p.first
        length = p.second
        target = start
        downX = lastX
        host.parent?.requestDisallowInterceptTouchEvent(true)
        cancelChildren?.invoke()
        host.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        preview(target, length)
    }

    /** true = the event belongs to the scrub, do not pass it on. */
    fun handle(ev: MotionEvent, cancel: () -> Unit): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                active = false
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                cancelChildren = cancel
                host.removeCallbacks(begin)
                if (allowed(ev)) host.postDelayed(begin, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                lastX = ev.x
                if (active) {
                    val moved = (ev.x - downX) / host.width.coerceAtLeast(1) * length
                    target = (start + moved.toLong()).coerceIn(0L, length)
                    preview(target, length)
                } else if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) {
                    host.removeCallbacks(begin)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                host.removeCallbacks(begin)
                if (active && ev.actionMasked != MotionEvent.ACTION_POINTER_DOWN) {
                    active = false
                    done(if (ev.actionMasked == MotionEvent.ACTION_UP) target else null)
                    return true
                }
            }
        }
        return active
    }
}

/** The icon rails step aside while the screen is touched or scrolled elsewhere. */
object P3xRails {
    private fun rail(a: MainActivity): View? = a.findViewById<View>(R.id.p3x_rail)?.parent as? View
    private var inside = false
    private var hidden = false
    private var lastScroll = 0L
    private var scrollWatched: java.lang.ref.WeakReference<View>? = null
    private var downX = 0f
    private var downY = 0f
    private var show: Runnable? = null

    fun touch(a: MainActivity, ev: MotionEvent) {
        val v = rail(a) ?: return
        val res = a.resources
        if (scrollWatched?.get() !== v) {
            scrollWatched = java.lang.ref.WeakReference(v)
            v.viewTreeObserver.addOnScrollChangedListener {
                lastScroll = android.os.SystemClock.uptimeMillis()
            }
        }
        // short landscape screens: smaller rails
        val small = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                res.configuration.screenHeightDp < 480
        v.pivotX = v.width.toFloat()
        v.pivotY = v.height / 2f
        v.scaleX = if (small) 0.75f else 1f
        v.scaleY = v.scaleX
        // a tap never moves the rail (it used to slide away before the click landed):
        // it only gets out of the way once a finger that started elsewhere really moves
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                show?.let { v.removeCallbacks(it) }
                // the mini player counts as "ours": pressing or swiping it leaves the rail alone
                val player = a.findViewById<android.view.ViewGroup>(org.akanework.gramophone.R.id.player_layout)
                val onMini = player != null && (0 until player.childCount).any {
                    val c = player.getChildAt(it)
                    c is org.akanework.gramophone.ui.components.PreviewBottomSheet && c.p3xUnder(ev)
                }
                inside = !hidden && (onMini || v.p3xUnder(ev, 16f * res.displayMetrics.density))
                downX = ev.rawX
                downY = ev.rawY
                if (inside) reveal(v)
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = android.view.ViewConfiguration.get(a).scaledTouchSlop
                if (!inside && !hidden &&
                    (abs(ev.rawX - downX) > slop || abs(ev.rawY - downY) > slop)
                ) {
                    hidden = true
                    v.animate().alpha(0f).translationX(v.width.toFloat()).setDuration(160)
                        .withLayer().start()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (hidden) {
                val r = object : Runnable {
                    override fun run() {
                        // a fling keeps scrolling after the finger left
                        if (android.os.SystemClock.uptimeMillis() - lastScroll < 250L)
                            v.postDelayed(this, 100L)
                        else reveal(v)
                    }
                }
                show = r
                v.postDelayed(r, 300L)
            }
        }
    }

    private fun reveal(v: View) {
        hidden = false
        v.animate().alpha(1f).translationX(0f).setDuration(180).withLayer().start()
    }
}

/** Per song lyric timing correction. Positive = the words light up earlier. */
object P3xLyricOffset {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("p3x_lyric_offset", 0)
    fun get(c: android.content.Context, id: String?): Long =
        if (id == null) 0L else prefs(c).getLong(id, 0L)
    fun set(c: android.content.Context, id: String, v: Long) {
        if (v == 0L) prefs(c).edit().remove(id).apply() else prefs(c).edit().putLong(id, v).apply()
    }
}
