package org.akanework.gramophone.ui.fragments.settings

import android.os.Bundle
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.fragments.BasePreferenceFragment
import org.akanework.gramophone.ui.fragments.BaseSettingsActivity

class OptimizationSettingsActivity : BaseSettingsActivity(
    R.string.p3x_opt_title,
    { OptimizationSettingsFragment() })

class OptimizationSettingsFragment : BasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_optimization, rootKey)
    }
}
