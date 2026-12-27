/*
 *     Copyright (C) 2025 nift4
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.logic.ui

import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.getBooleanStrict

open class BaseActivity : AppCompatActivity() {
    lateinit var prefs: SharedPreferences
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "pureDark" && (resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        ) {
            recreate()
        }
    }

    private var p3xScale = 0

    override fun attachBaseContext(newBase: android.content.Context) {
        p3xScale = org.akanework.gramophone.logic.P3xScale.signature(newBase)
        super.attachBaseContext(newBase)
        org.akanework.gramophone.logic.P3xScale.override(newBase)?.let {
            try {
                applyOverrideConfiguration(it)
            } catch (_: IllegalStateException) {
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (p3xScale != org.akanework.gramophone.logic.P3xScale.signature(this)) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // use the camera cutout strip too, instead of a black bar in landscape
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30)
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        if (prefs.getBooleanStrict("pureDark", true) &&
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        ) {
            setTheme(R.style.Theme_Gramophone_PureDark)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        super.onCreate(savedInstanceState)
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        super.onDestroy()
    }
}
