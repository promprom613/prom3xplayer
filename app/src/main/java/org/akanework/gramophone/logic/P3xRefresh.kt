package org.akanework.gramophone.logic

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.preference.PreferenceManager

/** Asks the display for its highest refresh rate (90 Hz) while any of our screens is open. */
object P3xRefresh {
    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) = apply(activity)
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    @Suppress("DEPRECATION")
    fun apply(activity: Activity) {
        try {
            val on = PreferenceManager.getDefaultSharedPreferences(activity)
                .getBoolean("p3x_hi_refresh", true)
            val w = activity.window ?: return
            if (Build.VERSION.SDK_INT >= 35) {
                w.decorView.setRequestedFrameRate(
                    if (on) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                    else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
                )
            }
            if (Build.VERSION.SDK_INT >= 23) {
                val d = activity.windowManager.defaultDisplay ?: return
                val best = if (on) d.supportedModes.maxOfOrNull { it.refreshRate } ?: 0f else 0f
                val lp = w.attributes
                if (lp.preferredRefreshRate != best) {
                    lp.preferredRefreshRate = best
                    w.attributes = lp
                }
            }
        } catch (_: Throwable) {
        }
    }
}
