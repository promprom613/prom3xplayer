package org.akanework.gramophone.logic

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.session.SessionCommand
import org.akanework.gramophone.ui.MainActivity

/** Sleep timer: when it ends the player is switched off completely (same as the power button). */
object P3xSleep {
    private val minutes = intArrayOf(0, 5, 10, 15, 30, 45, 60, 90, 120)

    fun show(a: MainActivity) {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.window?.setDimAmount(0.65f)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(18), dp(8), dp(10))
        }
        box.addView(TextView(a).apply {
            text = "Sleep timer: turn the player off in"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(16), 0, dp(16), dp(10))
        })
        box.addView(TextView(a).apply {
            text = "When this song ends"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            setOnClickListener {
                a.getPlayer()?.sendCustomCommand(
                    SessionCommand(GramophonePlaybackService.SERVICE_SET_TIMER, Bundle.EMPTY).apply {
                        customExtras.putInt("duration", 0)
                        customExtras.putBoolean("pauseOnEnd", true)
                        customExtras.putBoolean("powerOff", true)
                    }, Bundle.EMPTY
                )
                dialog.dismiss()
            }
        })
        for (m in minutes) {
            box.addView(TextView(a).apply {
                text = if (m == 0) "Off (cancel timer)" else "$m minutes"
                textSize = 16f
                setTextColor(if (m == 0) 0xFFFF6B6B.toInt() else Color.WHITE)
                setPadding(dp(16), dp(13), dp(16), dp(13))
                setOnClickListener {
                    val ms = m * 60_000
                    a.getPlayer()?.sendCustomCommand(
                        SessionCommand(GramophonePlaybackService.SERVICE_SET_TIMER, Bundle.EMPTY).apply {
                            customExtras.putInt("duration", ms)
                            customExtras.putBoolean("pauseOnEnd", false)
                            customExtras.putBoolean("powerOff", ms > 0)
                        }, Bundle.EMPTY
                    )
                    dialog.dismiss()
                }
            })
        }
        val panel = ScrollView(a).apply {
            isClickable = true
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
            clipToOutline = true
            addView(box)
        }
        val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            setMargins(dp(28), dp(40), dp(28), dp(40))
        })
        dialog.setContentView(root)
        dialog.show()
    }
}
