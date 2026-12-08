package org.akanework.gramophone.logic

import android.graphics.Rect
import android.view.View

/** Lets the floating ActionRail drive the library header buttons of the tab that is on screen. */
object P3xRailActions {
    const val SORT = 0
    const val SEARCH = 1
    const val MORE = 2

    class Entry(val rv: View, val sort: View, val search: View, val more: View, val sortOk: Boolean)

    val entries = HashMap<Any, Entry>()

    /** Popups of the header buttons anchor here while the rail fires them. */
    var anchor: View? = null

    private fun current(): Entry? =
        entries.values.firstOrNull { it.rv.isShown && it.rv.getGlobalVisibleRect(Rect()) }

    fun fire(kind: Int, from: View) {
        val e = current() ?: return
        val b = when (kind) {
            SORT -> if (e.sortOk) e.sort else return
            SEARCH -> e.search
            else -> e.more
        }
        anchor = from
        try {
            b.callOnClick()
        } finally {
            anchor = null
        }
    }
}
