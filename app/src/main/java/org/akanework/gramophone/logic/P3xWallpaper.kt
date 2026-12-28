package org.akanework.gramophone.logic

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.content.res.AppCompatResources
import androidx.preference.PreferenceManager
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import org.akanework.gramophone.R

/** The library background picture, decoded once and shared with the settings screens. */
object P3xWallpaper {
    private var key: String? = null
    private var cached: Bitmap? = null

    @Synchronized
    fun decode(c: Context, uri: Uri, w: Int, h: Int): Bitmap? {
        val lite = P3xOpt.on("opt_wallpaper_light")
        val k = "$uri|$w|$h|$lite"
        if (k == key) cached?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = if (lite) sample * 2 else sample
                if (lite) inPreferredConfig = Bitmap.Config.RGB_565
            }
            c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                .also { key = k; cached = it }
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    private fun ready(uri: String, w: Int, h: Int): Bitmap? =
        cached?.takeIf { key == "$uri|$w|$h|${P3xOpt.on("opt_wallpaper_light")}" }

    /** Settings screens: the library picture when one is chosen, else AMOLED black. */
    fun apply(a: Activity) {
        a.window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        val content = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        clear(content.getChildAt(0))
        val uri = PreferenceManager.getDefaultSharedPreferences(a)
            .getString("main_bg_uri", null)?.takeIf { it.isNotEmpty() } ?: return
        val dm = a.resources.displayMetrics
        ready(uri, dm.widthPixels, dm.heightPixels)?.let {
            a.window.setBackgroundDrawable(Picture(a, it))
            return
        }
        Thread {
            val bmp = decode(a.applicationContext, Uri.parse(uri), dm.widthPixels, dm.heightPixels)
                ?: return@Thread
            a.runOnUiThread {
                if (!a.isDestroyed) a.window.setBackgroundDrawable(Picture(a, bmp))
            }
        }.start()
    }

    private fun clear(v: View?) {
        if (v == null) return
        v.background = null
        if (v is AppBarLayout) {
            v.isLiftOnScroll = false
            v.statusBarForeground = null
        }
        if (v is CollapsingToolbarLayout) {
            v.contentScrim = null
            v.statusBarScrim = null
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) clear(v.getChildAt(i))
    }

    /** Center crop, the same dim and the same top and bottom fades as the library. */
    private class Picture(a: Activity, private val bmp: Bitmap) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val src = Rect()
        private val top = AppCompatResources.getDrawable(a, R.drawable.main_fade_top)
        private val bottom = AppCompatResources.getDrawable(a, R.drawable.main_fade_bottom)
        private val land = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        private val d = a.resources.displayMetrics.density

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            val scale = maxOf(b.width() / bmp.width.toFloat(), b.height() / bmp.height.toFloat())
            val w = (b.width() / scale).toInt()
            val h = (b.height() / scale).toInt()
            src.set((bmp.width - w) / 2, (bmp.height - h) / 2, (bmp.width + w) / 2, (bmp.height + h) / 2)
            canvas.drawBitmap(bmp, src, b, paint)
            canvas.drawColor(Color.argb(51, 0, 0, 0))
            val th = ((if (land) 72 else 280) * d).toInt()
            val bh = ((if (land) 120 else 400) * d).toInt()
            top?.setBounds(b.left, b.top, b.right, b.top + th)
            top?.draw(canvas)
            bottom?.setBounds(b.left, b.bottom - bh, b.right, b.bottom)
            bottom?.draw(canvas)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
