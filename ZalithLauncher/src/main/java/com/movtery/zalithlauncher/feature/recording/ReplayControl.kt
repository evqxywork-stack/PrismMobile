package com.movtery.zalithlauncher.feature.recording

import android.content.Context
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog

/** Separate game-menu entry; only a user's explicit Enable starts the rolling capture. */
class ReplayControl private constructor(
    private val context: Context,
    anchor: TextView,
    private val toggle: OnToggle,
    save: Runnable
) {
    fun interface OnToggle { fun invoke(seconds: Int) }

    private val lengths = intArrayOf(15, 30, 60)
    private val prefs = context.getSharedPreferences("prism_recording", Context.MODE_PRIVATE)
    private var selected = prefs.getInt("replay_seconds", 30).takeIf { it in lengths } ?: 30
    private lateinit var duration: Button
    private val startStop: Button
    private val saveButton: Button

    init {
        val ui = DesktopUi(context)
        val parent = anchor.parent as LinearLayout
        val group = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.text(context.getString(R.string.dotcraft_replay_title), 14, DesktopUi.TEXT, true))
        }
        parent.addView(group, parent.indexOfChild(anchor) + 1,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8); bottomMargin = ui.dp(4) })
        duration = ui.addButton(group, context.getString(R.string.dotcraft_replay_length, selected)) {
            PrismAlertDialog.Builder(context)
                .setTitle(R.string.dotcraft_replay_title)
                .setSingleChoiceItems(lengths.map { context.getString(R.string.dotcraft_replay_length, it) }.toTypedArray(),
                    lengths.indexOf(selected)) { dialog, index ->
                    selected = lengths[index]
                    prefs.edit().putInt("replay_seconds", selected).apply()
                    duration.text = context.getString(R.string.dotcraft_replay_length, selected)
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
        startStop = ui.addButton(group, context.getString(R.string.dotcraft_replay_enable)) { toggle.invoke(selected) }
        saveButton = ui.addButton(group, context.getString(R.string.dotcraft_replay_save), true) { save.run() }
        group.addView(ui.text(context.getString(R.string.dotcraft_replay_hint), 12, DesktopUi.MUTED))
        render(GameVideoRecorder.State.IDLE, 0, false, false)
    }

    fun toggleFromOverlay(){if(startStop.isEnabled)startStop.performClick()}
    fun saveFromOverlay(){if(saveButton.isEnabled)saveButton.performClick()}

    fun render(state: GameVideoRecorder.State, activeSeconds: Int, savePending: Boolean, permissionPending: Boolean) {
        val replay = activeSeconds > 0
        duration.isEnabled = state == GameVideoRecorder.State.IDLE && !permissionPending
        startStop.isEnabled = !permissionPending && (state == GameVideoRecorder.State.IDLE ||
            (replay && state == GameVideoRecorder.State.RECORDING))
        startStop.setText(if (replay) R.string.dotcraft_replay_disable else R.string.dotcraft_replay_enable)
        saveButton.isEnabled = replay && state == GameVideoRecorder.State.RECORDING && !savePending
        saveButton.setText(if (savePending) R.string.dotcraft_replay_saving else R.string.dotcraft_replay_save)
    }

    companion object {
        @JvmStatic fun attach(context: Context, anchor: TextView, toggle: OnToggle, save: Runnable) =
            ReplayControl(context, anchor, toggle, save)
    }
}
