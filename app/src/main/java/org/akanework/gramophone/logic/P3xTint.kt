package org.akanework.gramophone.logic

import android.app.Activity
import android.app.Application
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inspector.WindowInspector
import android.widget.CheckedTextView
import android.widget.CompoundButton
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

    /** a rounded button whose frame follows the accent too */
    const val TILE = "p3x_tile"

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
        // menus and dialogs are separate windows: when one takes focus, color it as well
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused && Build.VERSION.SDK_INT >= 29) root.post {
                WindowInspector.getGlobalWindowViews().forEach { attach(it) }
            }
        }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(listener)
                v.viewTreeObserver.addOnWindowFocusChangeListener(focus)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(listener)
                v.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            }
        })
        if (root.isAttachedToWindow) {
            root.viewTreeObserver.addOnPreDrawListener(listener)
            root.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        }
    }

    fun poke() {
        roots.keys.forEach { it.invalidate() }
    }

    private fun keepAlpha(old: Int, c: Int) = (c and 0x00FFFFFF) or (old and 0xFF000000.toInt())

    private fun walk(v: View, accent: Int) {
        if (v.visibility != View.VISIBLE || v is FullBottomSheet || v is LyricsView ||
            v.tag == SKIP || v.id == R.id.idle_play ||
            v.id == R.id.cover || v.id == R.id.preview_album_cover) return
        if (Build.VERSION.SDK_INT >= 29 && v.transitionAlpha == 0f) return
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
            // only a filled text button (not an icon button) needs dark text to stay readable
            val button = v as? MaterialButton
            val fill = if (button != null && button.icon == null && button.text.isNotEmpty()) button.backgroundTintList?.defaultColor ?: 0 else 0
            val c = if ((fill ushr 24) > 128 && ColorUtils.calculateLuminance(fill) > 0.4)
                0xFF000000.toInt() else accent
            val old = v.currentTextColor
            if (v.tag != KEEP && old != LikedSongs.PINK && old != PendingNext.BLUE) {
                val want = keepAlpha(old, c)
                if (old != want) v.setTextColor(want)
            }
            if (TextViewCompat.getCompoundDrawableTintList(v)?.defaultColor != c)
                TextViewCompat.setCompoundDrawableTintList(v, ColorStateList.valueOf(c))
            if (v is CompoundButton && v !is SwitchCompat && v.buttonTintList?.defaultColor != accent)
                v.buttonTintList = ColorStateList.valueOf(accent)
            if (v is CheckedTextView && v.checkMarkTintList?.defaultColor != accent)
                v.checkMarkTintList = ColorStateList.valueOf(accent)
            if (v is MaterialButton && v.icon != null && v.iconTint?.defaultColor != c)
                v.iconTint = ColorStateList.valueOf(c)
            if (v is SwitchCompat && v.getTag(R.id.p3x_tint) != accent) {
                v.setTag(R.id.p3x_tint, accent)
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.thumbTintList = ColorStateList(states, intArrayOf(0xFF000000.toInt(), accent))
                v.trackTintList = ColorStateList(states, intArrayOf(accent, 0xFF202020.toInt()))
            }
        } else if (v is ImageView) {
            if (v.id == R.id.queue_switch && v.getTag(R.id.p3x_tint) != accent) {
                v.setTag(R.id.p3x_tint, accent)
                (v.background?.mutate() as? GradientDrawable)
                    ?.setStroke((2 * v.resources.displayMetrics.density).toInt(), accent)
            }
            val tile = v.background
            if (v.tag == TILE && tile is GradientDrawable && v.getTag(R.id.p3x_tint) != accent) {
                v.setTag(R.id.p3x_tint, accent)
                tile.setColor((accent and 0x00FFFFFF) or 0x33000000)
                tile.setStroke((2 * v.resources.displayMetrics.density).toInt(),
                    (accent and 0x00FFFFFF) or (0x99 shl 24))
            }
            // icons only (vectors), never cover pictures
            val icon = v.drawable
            if (icon is VectorDrawable &&
                v.width <= 140 * v.resources.displayMetrics.density) {
                val old = v.imageTintList?.defaultColor ?: -1
                if (old != LikedSongs.PINK && old != accent) v.imageTintList = ColorStateList.valueOf(accent)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), accent)
    }
}
