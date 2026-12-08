package org.akanework.gramophone.logic

import android.graphics.Rect
import android.view.View

/** Lets the floating ActionRail drive the library header actions of the tab that is on screen. */
object P3xRailActions {
    const val SORT = 0
    const val SEARCH = 1
    const val MORE = 2

    interface Target {
        fun sort(anchor: View)
        fun search()
        fun more(anchor: View)
    }

    class Entry(val rv: View, val target: Target)

    val entries = HashMap<Any, Entry>()

    private fun current(): Entry? {
        val r = Rect()
        return entries.values.firstOrNull { it.rv.isShown && it.rv.getGlobalVisibleRect(r) }
            ?: entries.values.firstOrNull { it.rv.isShown }
    }

    fun fire(kind: Int, from: View) {
        val t = current()?.target ?: return
        when (kind) {
            SORT -> t.sort(from)
            SEARCH -> t.search()
            else -> t.more(from)
        }
    }
}
