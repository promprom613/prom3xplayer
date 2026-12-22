package org.akanework.gramophone.logic

import android.content.Context
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Songs hidden from the library. The files stay; playlists can still play them. */
object P3xHidden {
    private const val KEY = "p3x_hidden_ids"

    @Volatile
    private var cache: Set<String>? = null

    fun all(c: Context): Set<String> = cache ?: (PreferenceManager
        .getDefaultSharedPreferences(c.applicationContext)
        .getStringSet(KEY, null)?.toSet() ?: emptySet()).also { cache = it }

    fun isHidden(c: Context, id: String) = id in all(c)

    fun hide(c: Context, ids: List<String>) = save(c, all(c) + ids)

    fun unhide(c: Context, ids: List<String>) = save(c, all(c) - ids.toSet())

    private fun save(c: Context, set: Set<String>) {
        cache = set
        val app = c.applicationContext
        PreferenceManager.getDefaultSharedPreferences(app).edit().putStringSet(KEY, set).apply()
        CoroutineScope(Dispatchers.Default).launch { app.gramophoneApplication.reader.refresh() }
    }
}
