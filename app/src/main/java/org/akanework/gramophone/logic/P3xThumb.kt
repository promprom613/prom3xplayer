package org.akanework.gramophone.logic

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** The fast scroll handle, in the song accent. */
class P3xThumb(private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        P3xAccent.register(this)
    }

    override fun draw(canvas: Canvas) {
        paint.color = (P3xAccent.color and 0x00FFFFFF) or (0xCC shl 24)
        val b = bounds
        val r = 6 * density
        canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), r, r, paint)
    }

    override fun getIntrinsicWidth() = (12 * density).toInt()
    override fun getIntrinsicHeight() = (56 * density).toInt()
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
