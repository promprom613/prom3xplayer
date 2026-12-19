package org.akanework.gramophone.logic

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/**
 * Optimization switches (Settings, Optimization). Every option is on when its own switch is on
 * or when the Performance mode master switch is on.
 */
object P3xOpt {
    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
    }

    fun flag(key: String, def: Boolean): Boolean =
        try { prefs?.getBoolean(key, def) ?: def } catch (_: Throwable) { def }

    fun on(key: String): Boolean {
        val p = prefs ?: return false
        return try {
            p.getBoolean("opt_master", false) || p.getBoolean(key, false) || P3xAuto.wants(key)
        } catch (_: Throwable) {
            false
        }
    }

    /** How often the player progress bar redraws. */
    fun sliderInterval(): Long = if (on("opt_slow_progress")) 200L else 100L
}
