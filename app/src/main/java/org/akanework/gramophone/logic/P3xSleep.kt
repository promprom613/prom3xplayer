package org.akanework.gramophone.logic

import android.os.Bundle
import androidx.media3.session.SessionCommand
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.akanework.gramophone.ui.MainActivity

/** Sleep timer: when it ends the player is switched off completely (same as the power button). */
object P3xSleep {
    private val minutes = intArrayOf(0, 5, 10, 15, 30, 45, 60, 90, 120)

    fun show(a: MainActivity) {
        val labels = minutes.map { if (it == 0) "Off (cancel timer)" else "$it minutes" }.toTypedArray()
        MaterialAlertDialogBuilder(a)
            .setTitle("Sleep timer: turn the player off in")
            .setItems(labels) { _, i ->
                val ms = minutes[i] * 60_000
                a.getPlayer()?.sendCustomCommand(
                    SessionCommand(GramophonePlaybackService.SERVICE_SET_TIMER, Bundle.EMPTY).apply {
                        customExtras.putInt("duration", ms)
                        customExtras.putBoolean("pauseOnEnd", false)
                        customExtras.putBoolean("powerOff", ms > 0)
                    }, Bundle.EMPTY
                )
            }
            .show()
    }
}
