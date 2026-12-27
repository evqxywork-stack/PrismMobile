package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.ModpackWorldProtection
import com.movtery.zalithlauncher.utils.file.FileTools

/** Same new-instance setup for remote modpacks and local .zip/.mrpack imports. */
object ModpackInstallDialog {
    fun interface OnConfirm { fun confirm(plan: ModpackWorldProtection.Plan): Boolean }

    @JvmStatic
    fun show(context: Context, suggestedName: String, onConfirm: OnConfirm) =
        show(context, suggestedName, VersionsManager.getVersions().filter { it.isValid() }, onConfirm)

    internal fun show(context: Context, suggestedName: String, sources: List<Version>, onConfirm: OnConfirm): AlertDialog {
        val ui = DesktopUi(context)
        fun tr(en: String, ru: String) = ui.tr(en, ru)
        val root = ui.col().apply { setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(6)) }
        ui.line(root, tr("Install to a new instance. Existing instances will not be overwritten.",
            "Установка в новую сборку. Существующие сборки не перезаписываются."))
        val name = ui.edit(tr("New instance name", "Имя новой сборки"), FileTools.ensureValidFilename(suggestedName))
        name.contentDescription = tr("New instance name", "Имя новой сборки")
        root.addView(name, LinearLayout.LayoutParams(-1, ui.dp(42)))
        var selected: Version? = null
        val none = tr("No source (fresh install)", "Без источника (новая сборка)")
        val source = ui.button(none + " ▾") {}
        source.contentDescription = tr("Source instance", "Исходная сборка")
        val backup = CheckBox(context).apply {
            text = tr("Back up all source worlds before installing", "Создать копии всех миров перед установкой")
            contentDescription = tr("Automatic world backup", "Автоматические копии миров")
            buttonDrawable = context.getDrawable(R.drawable.dc_qt_check)
            buttonTintList = null
            setTextColor(DesktopUi.TEXT)
            textSize = 13f
            minHeight = ui.dp(40)
            visibility = View.GONE
        }
        if (sources.isNotEmpty()) {
            ui.rule(root)
            ui.line(root, tr("Updating a modpack? Select the previous instance.",
                "Обновляете модпак? Выберите прежнюю сборку."))
            root.addView(source, LinearLayout.LayoutParams(-1, ui.dp(42)))
            root.addView(backup, LinearLayout.LayoutParams(-1, -2))
            val explanation = ui.text(tr("Verified ZIP backups will be kept in the source instance’s World backups. The new instance is independent; worlds can be transferred by exporting/importing the ZIP copies.",
                "Проверенные ZIP-копии сохраняются в разделе «Копии миров» исходной сборки. Новая сборка независима; миры можно перенести экспортом и импортом ZIP-копий."), 12, DesktopUi.MUTED)
            explanation.visibility = View.GONE
            root.addView(explanation, LinearLayout.LayoutParams(-1, -2))
            source.setOnClickListener {
                PrismAlertDialog.Builder(context)
                    .setTitle(tr("Source instance", "Исходная сборка"))
                    .setSingleChoiceItems((listOf(none) + sources.map { it.getVersionName() }).toTypedArray(),
                        sources.indexOf(selected) + 1) { dialog, index ->
                        selected = sources.getOrNull(index - 1)
                        source.text = (selected?.getVersionName() ?: none) + " ▾"
                        backup.visibility = if (selected == null) View.GONE else View.VISIBLE
                        explanation.visibility = backup.visibility
                        backup.isChecked = selected != null
                        dialog.dismiss()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
        }
        val scroll = ui.scrolling(root)
        val dialog = PrismAlertDialog.Builder(context)
            .setTitle(tr("Install modpack", "Установить модпак"))
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Install", "Установить"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val customName = name.text.toString()
                if (customName.isBlank() || customName == "." || customName == "..") {
                    name.error = context.getString(R.string.generic_error_field_empty)
                    return@setOnClickListener
                }
                if (FileTools.isFilenameInvalid(name)) return@setOnClickListener
                val dest = VersionsManager.getVersionPath(customName)
                // Reject even incomplete existing instance directories, not only
                // folders that already contain a version JSON.
                if (runCatching { ModpackWorldProtection.requireFreshDestination(dest) }.isFailure) {
                    name.error = context.getString(R.string.version_install_exists)
                    return@setOnClickListener
                }
                val plan = ModpackWorldProtection.Plan(customName, dest, selected?.getGameDir(),
                    selected != null && backup.isChecked)
                if (onConfirm.confirm(plan)) dialog.dismiss()
            }
        }
        dialog.show()
        return dialog
    }
}
