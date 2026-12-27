package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.Configuration
import android.widget.LinearLayout
import android.widget.Toast

/** Layout spacing, independent of the launcher resource scale and in-game GUI. */
object PrismLayoutDensity {
    enum class Mode { AUTO, COMFORTABLE, DESKTOP }

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences("dotcraft_launcher_ui", Context.MODE_PRIVATE)

    fun get(context: Context): Mode =
        runCatching { Mode.valueOf(prefs(context).getString("window_density", Mode.AUTO.name) ?: Mode.AUTO.name) }
            .getOrDefault(Mode.AUTO)

    fun save(context: Context, mode: Mode): Boolean =
        prefs(context).edit().putString("window_density", mode.name).commit()

    fun compact(context: Context): Boolean {
        val configuration = context.resources.configuration
        // Explicit desktop mode still respects narrow screens. Unlike UI scale, this option
        // only changes spacing and framing, not the size of fonts or input controls.
        if (configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) return false
        return when (get(context)) {
            Mode.AUTO -> configuration.screenWidthDp >= 720
            Mode.COMFORTABLE -> false
            Mode.DESKTOP -> configuration.screenWidthDp >= 600
        }
    }

    private fun label(ui: DesktopUi, mode: Mode): String = when (mode) {
        Mode.AUTO -> ui.tr("Automatic", "Автоматически")
        Mode.COMFORTABLE -> ui.tr("Comfortable", "Свободный")
        Mode.DESKTOP -> ui.tr("Desktop compact", "Компактный (ПК)")
    }

    fun addControl(ui: DesktopUi, group: LinearLayout, isBusy: () -> Boolean, changed: () -> Unit) {
        val button = ui.button(label(ui, get(ui.context)) + " ▾") {}.apply { minimumHeight = ui.dp(38) }
        val title = ui.tr("Window spacing", "Плотность окон")
        button.contentDescription = title
        ui.settingRow(group, title, button, 230)
        if(!ui.nova)ui.line(group, ui.tr(
            "Desktop spacing keeps more settings visible in wide windows. Portrait windows keep comfortable spacing; interface scale is separate.",
            "Компактные окна показывают больше настроек по горизонтали. В портретной ориентации сохраняются свободные отступы; масштаб интерфейса задаётся отдельно."
        ))
        button.setOnClickListener {
            PrismMenu.show(button, title, Mode.entries.map { mode ->
                PrismMenu.Item(label(ui, mode), selected = mode == get(ui.context)) {
                    if (mode != get(ui.context)) {
                        if (isBusy()) Toast.makeText(ui.context, ui.tr("Wait for the current task.", "Дождитесь окончания операции."), Toast.LENGTH_SHORT).show()
                        else if (save(ui.context, mode)) changed()
                        else Toast.makeText(ui.context, ui.tr("Could not save spacing.", "Не удалось сохранить плотность."), Toast.LENGTH_SHORT).show()
                    }
                }
            }, 300)
        }
    }
}
