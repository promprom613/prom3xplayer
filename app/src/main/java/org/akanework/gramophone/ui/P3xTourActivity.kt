package org.akanework.gramophone.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.XmlResourceParser
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.materialswitch.MaterialSwitch
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.P3xAnim
import org.akanework.gramophone.logic.p3xAnimate
import org.akanework.gramophone.logic.p3xCancel
import org.akanework.gramophone.logic.p3xPop
import org.akanework.gramophone.logic.p3xStart
import org.akanework.gramophone.logic.ui.BaseActivity
import org.xmlpull.v1.XmlPullParser

/**
 * The tutorial suite: chapters, a progress bar, Back / Next / Skip, every feature as a small
 * mock card and every setting as a live control that writes the real preference at once.
 * Progress is saved after every step, so it resumes where it stopped.
 */
class P3xTourActivity : BaseActivity() {
    companion object {
        const val PREF_DONE = "p3x_tour_done"
        const val EXTRA_RESTART = "p3x_tour_restart"
        private const val PREF_STEP = "p3x_tour_step"
        private const val PREF_CHANGES = "p3x_tour_changes"
        private const val SEP = "\u0001"
        private const val NS = "http://schemas.android.com/apk/res/android"
        private const val APP = "http://schemas.android.com/apk/res-auto"
        private const val K_SWITCH = 1
        private const val K_LIST = 2
        private const val K_SEEK = 3
    }

    private class Spec(
        val key: String, val kind: Int, val title: String?, val summary: String?,
        val defBool: Boolean, val defStr: String?, val defInt: Int,
        val entries: Array<CharSequence>?, val values: Array<CharSequence>?,
        val min: Int, val max: Int
    )

    private val steps = P3xTourSteps.all
    private var specs: Map<String, Spec> = emptyMap()
    private var index = 0

    private lateinit var content: LinearLayout
    private lateinit var scroll: View
    private lateinit var progress: ProgressBar
    private lateinit var chapter: TextView
    private lateinit var counter: TextView
    private lateinit var dots: LinearLayout
    private lateinit var next: TextView
    private lateinit var back: TextView
    private lateinit var skip: TextView

    private val pickBackground =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
            }
            prefs.edit().putString("main_bg_uri", uri.toString()).apply()
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_p3x_tour)
        val root = findViewById<View>(R.id.tour_root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        content = findViewById(R.id.tour_content)
        scroll = findViewById(R.id.tour_scroll)
        progress = findViewById(R.id.tour_progress)
        chapter = findViewById(R.id.tour_chapter)
        counter = findViewById(R.id.tour_counter)
        dots = findViewById(R.id.tour_dots)
        next = findViewById(R.id.tour_next)
        back = findViewById(R.id.tour_back)
        skip = findViewById(R.id.tour_skip)
        progress.progressTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
        progress.progressBackgroundTintList = ColorStateList.valueOf(0xFF2A2A2A.toInt())
        specs = loadSpecs()
        for (i in P3xTourSteps.chapterNames.indices) {
            dots.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(4), 1f).also {
                    it.marginStart = dp(2)
                    it.marginEnd = dp(2)
                }
            })
        }

        val restart = intent.getBooleanExtra(EXTRA_RESTART, false)
        if (restart && savedInstanceState == null) {
            prefs.edit().remove(PREF_STEP).remove(PREF_CHANGES).apply()
        }
        index = prefs.getInt(PREF_STEP, 0).coerceIn(0, steps.size)

        next.setOnClickListener {
            if (index >= steps.size) finishTour() else show(index + 1, 1)
        }
        back.setOnClickListener { goBack() }
        skip.setOnClickListener { finishTour() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        show(index, 0)
    }

    private fun goBack() {
        if (index > 0) show(index - 1, -1) else finishTour()
    }

    private fun finishTour() {
        prefs.edit().putBoolean(PREF_DONE, true).remove(PREF_STEP).remove(PREF_CHANGES).apply()
        finish()
    }

    // ------------------------------------------------------------------ preference specs

    private fun loadSpecs(): Map<String, Spec> {
        val out = HashMap<String, Spec>()
        val files = intArrayOf(
            R.xml.settings_top, R.xml.settings_appearance, R.xml.settings_player,
            R.xml.settings_behavior, R.xml.settings_audio, R.xml.settings_replaygain,
            R.xml.settings_lyric, R.xml.settings_experimental, R.xml.settings_about,
            R.xml.settings_optimization
        )
        for (f in files) {
            val p = resources.getXml(f)
            try {
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val key = p.getAttributeValue(NS, "key")
                        if (key != null) {
                            try {
                                out[key] = readSpec(p, key)
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    ev = p.next()
                }
            } finally {
                p.close()
            }
        }
        return out
    }

    private fun attrString(p: XmlResourceParser, name: String): String? {
        val r = p.getAttributeResourceValue(NS, name, 0)
        return if (r != 0) try {
            getString(r)
        } catch (_: Throwable) {
            null
        } else p.getAttributeValue(NS, name)
    }

    private fun readSpec(p: XmlResourceParser, key: String): Spec {
        val tag = p.name ?: ""
        val kind = when {
            tag.endsWith("SwitchPreferenceCompat") -> K_SWITCH
            tag.endsWith("DropDownPreference") || tag.endsWith("ListPreference") -> K_LIST
            tag.endsWith("SeekBarPreference") -> K_SEEK
            else -> 0
        }
        val dRes = p.getAttributeResourceValue(NS, "defaultValue", 0)
        var defBool = false
        var defInt = 0
        var defStr: String? = null
        try {
            when (kind) {
                K_SWITCH -> defBool = if (dRes != 0) resources.getBoolean(dRes)
                else p.getAttributeBooleanValue(NS, "defaultValue", false)

                K_SEEK -> defInt = if (dRes != 0) resources.getInteger(dRes)
                else p.getAttributeIntValue(NS, "defaultValue", 0)

                K_LIST -> defStr = attrString(p, "defaultValue")
            }
        } catch (_: Throwable) {
        }
        val eRes = p.getAttributeResourceValue(NS, "entries", 0)
        val vRes = p.getAttributeResourceValue(NS, "entryValues", 0)
        return Spec(
            key, kind, attrString(p, "title"), attrString(p, "summary"), defBool, defStr, defInt,
            if (eRes != 0) resources.getTextArray(eRes) else null,
            if (vRes != 0) resources.getTextArray(vRes) else null,
            p.getAttributeIntValue(APP, "min", 0), p.getAttributeIntValue(NS, "max", 100)
        )
    }

    private fun getBool(s: Spec) = try {
        prefs.getBoolean(s.key, s.defBool)
    } catch (_: Throwable) {
        s.defBool
    }

    private fun getStr(s: Spec) = try {
        prefs.getString(s.key, s.defStr) ?: s.defStr
    } catch (_: Throwable) {
        s.defStr
    }

    private fun getInt(s: Spec) = try {
        prefs.getInt(s.key, s.defInt)
    } catch (_: Throwable) {
        s.defInt
    }

    private fun seekText(s: Spec, v: Int): String = when (s.key) {
        "rg_boost_gain", "rg_no_rg_gain" -> getString(R.string.d_db, v)
        "rg_rg_gain" -> getString(R.string.d_db, v - 15)
        else -> v.toString()
    }

    private fun valueText(s: Spec): String = when (s.kind) {
        K_SWITCH -> getString(if (getBool(s)) R.string.p3x_tour_on else R.string.p3x_tour_off)
        K_LIST -> {
            val cur = getStr(s)
            val i = s.values?.indexOfFirst { it.toString() == cur } ?: -1
            if (i >= 0) s.entries?.getOrNull(i)?.toString() ?: cur.orEmpty() else cur.orEmpty()
        }

        K_SEEK -> seekText(s, getInt(s))
        else -> ""
    }

    /** Remembers the value a setting had before the tour first changed it (for the summary). */
    private fun remember(s: Spec) {
        val set = (prefs.getStringSet(PREF_CHANGES, null) ?: emptySet()).toMutableSet()
        if (set.none { it.startsWith(s.key + SEP) }) {
            set.add(s.key + SEP + valueText(s))
            prefs.edit().putStringSet(PREF_CHANGES, set).apply()
        }
    }

    // ------------------------------------------------------------------ showing steps

    private fun show(i: Int, dir: Int) {
        index = i.coerceIn(0, steps.size)
        prefs.edit().putInt(PREF_STEP, index).apply()
        content.removeAllViews()
        try {
            if (index >= steps.size) buildSummary() else buildStep(steps[index])
        } catch (_: Throwable) {
            // a step that cannot be built is skipped, never a crash
            if (dir < 0 && index > 0) show(index - 1, dir)
            else if (index < steps.size) show(index + 1, 1)
            return
        }
        updateChrome()
        scroll.scrollTo(0, 0)
        content.p3xCancel()
        content.alpha = 0f
        content.translationX = (if (dir == 0) 0 else dir * dp(24)).toFloat()
        content.p3xAnimate().alpha(1f).translationX(0f).setDuration(260).start()
    }

    private fun updateChrome() {
        val n = steps.size
        val ch = if (index >= n) P3xTourSteps.chapterNames.size else steps[index].chapter - 1
        chapter.text = if (index >= n) getString(R.string.p3x_tour_sum_chapter)
        else getString(R.string.p3x_tour_chapter, ch + 1, P3xTourSteps.chapterNames.size,
            getString(P3xTourSteps.chapterNames[ch]))
        counter.text = getString(R.string.p3x_tour_counter, minOf(index + 1, n), n)
        val target = index * 1000 / n
        ObjectAnimator.ofInt(progress, "progress", progress.progress, target).apply {
            duration = P3xAnim.ms(350)
            p3xStart(350)
        }
        for (i in 0 until dots.childCount) {
            dots.getChildAt(i).background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(if (i <= ch) 0xFFFFFFFF.toInt() else 0xFF2A2A2A.toInt())
            }
        }
        next.setText(if (index >= n) R.string.p3x_tour_finish else R.string.p3x_tour_next)
        back.visibility = if (index > 0) View.VISIBLE else View.INVISIBLE
        skip.visibility = if (index >= n) View.INVISIBLE else View.VISIBLE
    }

    private fun text(t: CharSequence, sp: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = t
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun gap(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(h))
    }

    private fun pill(label: CharSequence, selected: Boolean, onClick: () -> Unit) =
        text(label, 14f, if (selected) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), selected).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(if (selected) 0xFFFFFFFF.toInt() else 0xFF0E0E0E.toInt())
                setStroke(dp(1), 0xFF2A2A2A.toInt())
            }
            setOnClickListener { onClick() }
        }

    private fun buildStep(step: Step) {
        val spec = specs[step.id]
        val title = if (step.title != 0) getString(step.title) else spec?.title ?: step.id
        content.addView(text(title, 26f, 0xFFFFFFFF.toInt(), true))
        content.addView(gap(14))
        if (step.mock != 0) {
            P3xTourMocks.build(this, step.mock, step.arg)?.let {
                content.addView(it)
                content.addView(gap(14))
            }
        } else if (step.icon != 0) {
            content.addView(FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0xFF0E0E0E.toInt())
                    setStroke(dp(1), 0xFF2A2A2A.toInt())
                }
                addView(ImageView(this@P3xTourActivity).apply {
                    setImageResource(step.icon)
                    setColorFilter(0xFFFFFFFF.toInt())
                    layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
                })
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120))
            })
            content.addView(gap(14))
        }
        val body = if (step.body != 0) getString(step.body) else spec?.summary
        if (!body.isNullOrEmpty()) {
            content.addView(text(body, 16f, 0xFFCFCFCF.toInt()).apply { setLineSpacing(0f, 1.15f) })
            content.addView(gap(18))
        }
        if (step.open == null && !step.pickBg && spec != null) {
            when (spec.kind) {
                K_SWITCH -> content.addView(switchControl(spec))
                K_LIST -> content.addView(listControl(spec))
                K_SEEK -> content.addView(seekControl(spec))
            }
        }
        if (step.pickBg) {
            content.addView(pill(getString(R.string.p3x_tour_pick), true) {
                try {
                    pickBackground.launch(arrayOf("image/*"))
                } catch (_: Throwable) {
                }
            })
            content.addView(gap(10))
            content.addView(pill(getString(R.string.p3x_tour_clear), false) {
                prefs.edit().remove("main_bg_uri").apply()
            })
        } else if (step.open != null) {
            content.addView(pill(getString(R.string.p3x_tour_open), true) {
                try {
                    startActivity(Intent(this, step.open))
                } catch (_: Throwable) {
                }
            })
        }
    }

    private fun controlBox() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(0xFF0E0E0E.toInt())
            setStroke(dp(1), 0xFF2A2A2A.toInt())
        }
    }

    private fun switchControl(s: Spec): View {
        val box = controlBox()
        val label = text(valueText(s), 16f, 0xFFFFFFFF.toInt(), true)
        label.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        val sw = MaterialSwitch(this)
        sw.isChecked = getBool(s)
        sw.setOnCheckedChangeListener { v, on ->
            remember(s)
            prefs.edit().putBoolean(s.key, on).apply()
            label.text = valueText(s)
            v.p3xPop()
        }
        box.addView(label)
        box.addView(sw)
        return box
    }

    private fun listControl(s: Spec): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val entries = s.entries ?: return wrap
        val values = s.values ?: return wrap
        fun fill() {
            wrap.removeAllViews()
            val cur = getStr(s)
            for (i in entries.indices) {
                val v = values.getOrNull(i)?.toString() ?: continue
                wrap.addView(pill(entries[i], v == cur) {
                    remember(s)
                    prefs.edit().putString(s.key, v).apply()
                    if (s.key == "theme_mode") {
                        AppCompatDelegate.setDefaultNightMode(
                            when (v) {
                                "1" -> AppCompatDelegate.MODE_NIGHT_YES
                                "2" -> AppCompatDelegate.MODE_NIGHT_NO
                                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                            }
                        )
                    }
                    fill()
                }.also {
                    it.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).also { lp -> lp.bottomMargin = dp(8) }
                })
            }
        }
        fill()
        return wrap
    }

    private fun seekControl(s: Spec): View {
        val box = controlBox()
        box.orientation = LinearLayout.VERTICAL
        val label = text(seekText(s, getInt(s)), 16f, 0xFFFFFFFF.toInt(), true)
        val bar = SeekBar(this)
        bar.max = (s.max - s.min).coerceAtLeast(1)
        bar.progress = (getInt(s) - s.min).coerceIn(0, bar.max)
        bar.progressTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
        bar.thumbTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                label.text = seekText(s, p + s.min)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                remember(s)
                prefs.edit().putInt(s.key, sb.progress + s.min).apply()
            }
        })
        box.addView(label)
        box.addView(bar, LinearLayout.LayoutParams(-1, -2))
        return box
    }

    private fun buildSummary() {
        content.addView(text(getString(R.string.p3x_tour_sum_title), 26f, 0xFFFFFFFF.toInt(), true))
        content.addView(gap(14))
        val lines = ArrayList<String>()
        for (e in prefs.getStringSet(PREF_CHANGES, null) ?: emptySet()) {
            val at = e.indexOf(SEP)
            if (at < 0) continue
            val s = specs[e.substring(0, at)] ?: continue
            val old = e.substring(at + 1)
            val cur = valueText(s)
            if (old != cur) lines.add(getString(R.string.p3x_tour_sum_line, s.title ?: s.key, old, cur))
        }
        if (lines.isEmpty()) {
            content.addView(text(getString(R.string.p3x_tour_sum_none), 16f, 0xFFCFCFCF.toInt()))
        } else {
            content.addView(text(getString(R.string.p3x_tour_sum_head), 14f, 0xFFB8B8B8.toInt(), true))
            content.addView(gap(8))
            for (l in lines.sorted()) {
                content.addView(text(l, 16f, 0xFFFFFFFF.toInt()).apply { setPadding(0, dp(4), 0, dp(4)) })
            }
        }
        content.addView(gap(18))
        content.addView(text(getString(R.string.p3x_tour_sum_replay), 14f, 0xFF6E6E6E.toInt()))
    }
}
