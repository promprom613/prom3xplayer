package org.akanework.gramophone.logic

import android.view.MotionEvent
import androidx.media3.common.MediaItem
import androidx.recyclerview.widget.RecyclerView

/** Long press a song, then slide: selects the range under the finger and scrolls at the edges. */
class P3xDragSelect(
    private val rv: RecyclerView,
    private val adapter: RecyclerView.Adapter<*>,
    private val songs: () -> List<MediaItem>,
) : RecyclerView.SimpleOnItemTouchListener() {
    private var anchor = -1
    private var last = -1
    private var value = true
    private var before = emptySet<String>()
    private var x = 0f
    private var y = 0f
    private var speed = 0
    private var startY = Float.NaN
    private var scrolling = false

    private val scroll = object : Runnable {
        override fun run() {
            if (anchor < 0 || speed == 0) {
                scrolling = false
                return
            }
            rv.scrollBy(0, speed)
            extend()
            rv.postOnAnimation(this)
        }
    }

    fun arm(position: Int) {
        val item = songs().getOrNull(position) ?: return
        anchor = position
        startY = Float.NaN
        last = position
        value = P3xSelection.has(item.mediaId)
        before = P3xSelection.items.keys.toSet()
        rv.parent?.requestDisallowInterceptTouchEvent(true)
    }

    private fun extend() {
        val low = (rv.height - rv.paddingBottom - 1f).coerceAtLeast(1f)
        val child = rv.findChildViewUnder(x.coerceIn(1f, rv.width - 1f), y.coerceIn(1f, low)) ?: return
        val holder = rv.getChildViewHolder(child)
        if (holder.bindingAdapter !== adapter) return
        val now = holder.bindingAdapterPosition
        if (now < 0 || now == last) return
        val list = songs()
        val range = minOf(anchor, now)..maxOf(anchor, now)
        for (i in minOf(anchor, now, last)..maxOf(anchor, now, last)) {
            val item = list.getOrNull(i) ?: continue
            // inside the range: like the first song; left the range again: as it was
            val want = if (i in range) value else item.mediaId in before
            if (P3xSelection.has(item.mediaId) != want) P3xSelection.toggle(item)
        }
        last = now
    }

    private fun handle(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                x = e.x
                y = e.y
                val d = rv.resources.displayMetrics.density
                if (startY.isNaN()) startY = y
                // a wide zone at each end; the deeper the thumb, the faster (squared)
                val edge = 190 * d
                val bottom = rv.height - rv.paddingBottom
                val up = ((edge - y) / edge).coerceIn(0f, 1.3f)
                val down = ((y - bottom + edge) / edge).coerceIn(0f, 1.3f)
                speed = when {
                    up > 0f && y < startY - 12 * d -> -(up * up * 52 * d).toInt()
                    down > 0f && y > startY + 12 * d -> (down * down * 52 * d).toInt()
                    else -> 0
                }
                extend()
                if (speed != 0 && !scrolling) {
                    scrolling = true
                    rv.postOnAnimation(scroll)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                anchor = -1
                speed = 0
            }
        }
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        if (anchor < 0) return false
        val moving = e.actionMasked == MotionEvent.ACTION_MOVE
        handle(e)
        return moving
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = handle(e)
}
