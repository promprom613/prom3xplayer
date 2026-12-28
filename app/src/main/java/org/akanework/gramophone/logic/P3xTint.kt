package org.akanework.gramophone.logic

import android.app.Activity
import android.app.Application
import android.content.res.ColorStateList
import android.graphics.drawable.VectorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.TextViewCompat
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.button.MaterialButton
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.components.FullBottomSheet
import org.akanework.gramophone.ui.components.LyricsView
import org.akanework.gramophone.ui.components.TabRail
import java.util.WeakHashMap

/** Paints every text and icon outside the player screen in the current song accent. */
object P3xTint {
    /** a view tagged with this keeps its own colors, children included */
    const val SKIP = "p3x_notint"

    /** a text tagged with this is being colored by someone else right now */
    const val KEEP = "p3x_keep"

    private val roots = WeakHashMap<View, Boolean>()

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (activity is MainActivity || activity.javaClass.name.contains(".settings."))
                    attach(activity.window.decorView)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun attach(root: View) {
        if (roots.put(root, true) != null) return
        // runs before every frame, so rows that were just bound are colored before they show
        val listener = ViewTreeObserver.OnPreDrawListener {
            walk(root, P3xAccent.color)
            true
        }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(listener)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(listener)
            }
        })
        if (root.isAttachedToWindow) root.viewTreeObserver.addOnPreDrawListener(listener)
    }

    fun poke() {
        roots.keys.forEach { it.invalidate() }
    }

    private fun keepAlpha(old: Int, c: Int) = (c and 0x00FFFFFF) or (old and 0xFF000000.toInt())

    private fun walk(v: View, accent: Int) {
        if (v.visibility != View.VISIBLE || v is FullBottomSheet || v is LyricsView ||
            v.tag == SKIP || v.id == R.id.idle_play ||
            v.id == R.id.cover || v.id == R.id.preview_album_cover) return
        if (v is TabRail) {
            v.p3xAccent(accent)
            return
        }
        if (v is CollapsingToolbarLayout && v.getTag(R.id.p3x_tint) != accent) {
            v.setTag(R.id.p3x_tint, accent)
            v.setExpandedTitleColor(accent)
            v.setCollapsedTitleTextColor(accent)
        }
        if (v is TextView) {
            // a filled light button needs dark content to stay readable
            val fill = (v as? MaterialButton)?.backgroundTintList?.defaultColor ?: 0
            val c = if ((fill ushr 24) > 128 && ColorUtils.calculateLuminance(fill) > 0.4)
                0xFF000000.toInt() else accent
            val old = v.currentTextColor
            if (v.tag != KEEP && old != LikedSongs.PINK && old != PendingNext.BLUE) {
                val want = keepAlpha(old, c)
                if (old != want) v.setTextColor(want)
            }
            val compound = TextViewCompat.getCompoundDrawableTintList(v)
            if (compound?.defaultColor != c && v.compoundDrawablesRelative.any { it != null })
                TextViewCompat.setCompoundDrawableTintList(v, ColorStateList.valueOf(c))
            if (v is MaterialButton && v.icon != null && v.iconTint?.defaultColor != c)
                v.iconTint = ColorStateList.valueOf(c)
            if (v is SwitchCompat && v.getTag(R.id.p3x_tint) != accent) {
                v.setTag(R.id.p3x_tint, accent)
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.thumbTintList = ColorStateList(states, intArrayOf(0xFF000000.toInt(), accent))
                v.trackTintList = ColorStateList(states, intArrayOf(accent, 0xFF202020.toInt()))
            }
        } else if (v is ImageView) {
            // icons only (vectors), never cover pictures
            val icon = v.drawable
            if (icon is VectorDrawable &&
                v.width <= 72 * v.resources.displayMetrics.density) {
                val old = v.imageTintList?.defaultColor ?: -1
                if (old != LikedSongs.PINK && old != accent) v.imageTintList = ColorStateList.valueOf(accent)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), accent)
    }
}
