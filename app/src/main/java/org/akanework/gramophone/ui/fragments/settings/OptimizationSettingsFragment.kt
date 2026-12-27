package org.akanework.gramophone.ui.fragments.settings

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.P3xBackup
import org.akanework.gramophone.ui.fragments.BasePreferenceFragment
import org.akanework.gramophone.ui.fragments.BaseSettingsActivity

class OptimizationSettingsActivity : BaseSettingsActivity(
    R.string.p3x_opt_title,
    { OptimizationSettingsFragment() })

class OptimizationSettingsFragment : BasePreferenceFragment() {
    private val saveLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) say(if (P3xBackup.write(requireContext(), uri)) "Backup saved." else "Backup failed.", false)
    }
    private val openLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            org.akanework.gramophone.logic.P3xUndo.confirm(
                requireContext(), "Restore this backup? It replaces your current data.", action = "Restore"
            ) {
                if (P3xBackup.read(requireContext(), uri)) say("Restored. The app closes now, open it again.", true)
                else say("That file is not a prom3xplayer backup.", false)
            }
        }
    }

    private fun say(msg: String, quit: Boolean) {
        MaterialAlertDialogBuilder(requireContext()).setMessage(msg)
            .setCancelable(!quit)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (quit) android.os.Process.killProcess(android.os.Process.myPid())
            }.show()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_optimization, rootKey)
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        when (preference.key) {
            "p3x_backup" -> saveLauncher.launch("prom3xplayer-backup.zip")
            "p3x_restore" -> openLauncher.launch(arrayOf("*/*"))
            "p3x_bisect" -> {
                org.akanework.gramophone.logic.P3xBisect.pending = true
                requireActivity().finish()
            }
        }
        return super.onPreferenceTreeClick(preference)
    }
}
