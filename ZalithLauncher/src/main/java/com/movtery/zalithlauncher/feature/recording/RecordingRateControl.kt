package com.movtery.zalithlauncher.feature.recording

import android.content.Context
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.setting.AllSettings

/** Live game-menu control. Preference is saved; the recorder validates the actual codec mode. */
object RecordingRateControl {
    private val rates = intArrayOf(15, 24, 30, 60, 90, 120)

    @JvmStatic fun currentFps(): Int = GameVideoRecorder.normalizeFps(AllSettings.gameRecordingFps.getValue())

    @JvmStatic fun attach(context: Context, button: TextView) {
        fun refresh() { button.text = context.getString(R.string.dotcraft_record_fps_value, currentFps()) }
        refresh()
        button.setOnClickListener {
            val labels = rates.map { "$it FPS" }.toTypedArray()
            com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(context)
                .setTitle(R.string.dotcraft_record_fps_title)
                .setSingleChoiceItems(labels, rates.indexOf(currentFps())) { dialog, index ->
                    AllSettings.gameRecordingFps.put(rates[index]).save()
                    refresh()
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }
}
