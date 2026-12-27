package org.akanework.gramophone.logic

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.DisplayMetrics
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.preference.PreferenceManager
import kotlin.math.roundToInt

/**
 * The app's own size: the device's display size and font size settings are ignored and the short
 * side of the screen counts as 384dp (at 100%) on every phone.
 */
object P3xScale {
    private const val ON = "p3x_scale_on"
    private const val PCT = "p3x_scale_pct"
    private const val DESIGN = 384f

    private fun prefs(c: Context) = PreferenceManager.getDefaultSharedPreferences(c)

    /** Changes when the settings do: activities recreate themselves then. */
    fun signature(c: Context) =
        if (prefs(c).getBoolean(ON, false)) prefs(c).getInt(PCT, 100) else 0

    /** The override to apply in attachBaseContext, or null to leave the phone's values alone. */
    fun override(base: Context): Configuration? = try {
        val pct = signature(base)
        if (pct == 0) null else config(base.resources.configuration, pct)
    } catch (_: Throwable) {
        null // a size option must never stop the app from opening
    }

    private fun config(old: Configuration, pct: Int): Configuration? {
        val dm = Resources.getSystem().displayMetrics
        val short = minOf(dm.widthPixels, dm.heightPixels)
        // tablets keep their own layout
        if (short * 160f / DisplayMetrics.DENSITY_DEVICE_STABLE >= 600f) return null
        val dpi = (short * 160f / (DESIGN * 100f / pct)).roundToInt()
        val k = old.densityDpi.toFloat() / dpi
        return Configuration().also {
            it.fontScale = 1f
            it.densityDpi = dpi
            it.screenWidthDp = (old.screenWidthDp * k).roundToInt()
            it.screenHeightDp = (old.screenHeightDp * k).roundToInt()
            it.smallestScreenWidthDp = (old.smallestScreenWidthDp * k).roundToInt()
        }
    }

    /** For the preview only. */
    private fun scaled(base: Context, pct: Int): Context =
        config(base.resources.configuration, pct)?.let { base.createConfigurationContext(it) } ?: base

    /** Settings popup: switch, slider and a live preview drawn at the chosen size. */
    fun show(a: Activity) {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val app = a.applicationContext
        var pct = prefs(a).getInt(PCT, 100)
        val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.window?.setDimAmount(0.7f)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
        }
        fun text(c: Context, s: String, size: Float, color: Int = Color.WHITE) =
            TextView(c).apply { text = s; textSize = size; setTextColor(color) }
        box.addView(text(a, "App size", 20f))
        val toggle = Switch(a).apply {
            text = "Ignore the phone's display and font size"
            setTextColor(Color.WHITE)
            isChecked = prefs(a).getBoolean(ON, false)
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(toggle)
        val label = text(a, "", 14f, Color.LTGRAY)
        box.addView(label)
        val bar = SeekBar(a).apply { max = 60; progress = pct - 70 }
        box.addView(bar)
        val preview = FrameLayout(a)
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))

        fun draw() {
            val device = app.createConfigurationContext(Configuration(app.resources.configuration))
            val c = if (toggle.isChecked) scaled(device, pct) else device
            val m = c.resources.displayMetrics.density
            fun p(v: Int) = (v * m).toInt()
            label.text = if (toggle.isChecked) "Size $pct%" else "Off: following the phone"
            bar.isEnabled = toggle.isChecked
            val page = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(p(12), p(8), p(12), p(12))
                background = GradientDrawable().apply {
                    setColor(0xFF181818.toInt()); cornerRadius = 16f * m
                }
            }
            listOf("Song title goes here" to "Artist name", "Another song" to "Another artist")
                .forEach { (t, s) ->
                    val row = LinearLayout(c).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, p(8), 0, p(8))
                    }
                    row.addView(FrameLayout(c).apply { setBackgroundColor(0xFF555555.toInt()) },
                        LinearLayout.LayoutParams(p(56), p(56)))
                    row.addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(p(14), 0, 0, 0)
                        addView(text(c, t, 17f))
                        addView(text(c, s, 14f, Color.GRAY))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(text(c, "⋮", 22f))
                    page.addView(row)
                }
            val controls = LinearLayout(c)
            listOf("⏮", "▶", "⏭").forEach {
                controls.addView(text(c, it, 34f).apply { gravity = Gravity.CENTER },
                    LinearLayout.LayoutParams(0, p(64), 1f))
            }
            page.addView(controls)
            preview.removeAllViews()
            preview.addView(page, FrameLayout.LayoutParams(-1, -2))
        }
        toggle.setOnCheckedChangeListener { _, _ -> draw() }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) {
                pct = v + 70
                draw()
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val buttons = LinearLayout(a).apply { gravity = Gravity.END }
        fun button(s: String, click: () -> Unit) = buttons.addView(text(a, s, 16f).apply {
            setPadding(dp(18), dp(14), dp(6), dp(6))
            setOnClickListener { click() }
        })
        button("Cancel") { dialog.dismiss() }
        button("Apply") {
            prefs(a).edit().putBoolean(ON, toggle.isChecked).putInt(PCT, pct).apply()
            dialog.dismiss()
            a.recreate()
        }
        box.addView(buttons)
        draw()
        val panel = ScrollView(a).apply {
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
            clipToOutline = true
            addView(box)
        }
        val root = FrameLayout(a)
        root.addView(panel, FrameLayout.LayoutParams(minOf(a.resources.displayMetrics.widthPixels - dp(32), dp(420)),
            -2, Gravity.CENTER).apply { setMargins(0, dp(20), 0, dp(20)) })
        dialog.setContentView(root)
        dialog.show()
    }
}
