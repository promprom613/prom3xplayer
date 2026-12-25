package org.akanework.gramophone.logic

import android.content.Context

/**
 * Songs longer than 4 minutes remember where they were left (not the first or last 30 s).
 * The player shows that spot as a small white line on the seek bar.
 */
object P3xResume {
    private const val LONG = 240_000L
    private const val EDGE = 30_000L

    /** Where each song stood when it was started this time, so the line does not move. */
    private val marks = HashMap<String, Long>()

    private fun prefs(c: Context) = c.getSharedPreferences("p3x_resume", 0)

    fun remember(c: Context, id: String, pos: Long, length: Long) {
        if (length <= LONG || pos < EDGE) return
        if (pos > length - EDGE) prefs(c).edit().remove(id).apply()
        else prefs(c).edit().putLong(id, pos).apply()
    }

    fun start(c: Context, id: String) {
        marks[id] = prefs(c).getLong(id, 0L)
    }

    /** 0..1 position of the line, or -1 for none. */
    fun mark(id: String?, length: Long): Float {
        val at = marks[id ?: return -1f] ?: return -1f
        return if (at <= 0L || length <= LONG || at >= length) -1f else at.toFloat() / length
    }
}
