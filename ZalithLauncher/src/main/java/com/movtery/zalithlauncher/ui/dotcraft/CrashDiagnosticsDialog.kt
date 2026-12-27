package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer
import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer.Cause
import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer.Confidence
import com.movtery.zalithlauncher.feature.diagnostics.CrashAnalyzer.Source
import com.movtery.zalithlauncher.task.TaskExecutors
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Same entry point for Tools and the crash screen. Analysis is asynchronous, local and read-only. */
object CrashDiagnosticsDialog {
    @JvmStatic @JvmOverloads
    fun show(activity: Activity, gameDir: File? = null): AlertDialog {
        val ui = DesktopUi(activity)
        val content = ui.col().apply { setPadding(ui.dp(10), ui.dp(3), ui.dp(10), ui.dp(8)) }
        val scroll = ui.scrolling(content)
        val height = (activity.resources.displayMetrics.heightPixels - ui.dp(135)).coerceIn(ui.dp(135), ui.dp(500))
        val host = ui.col().apply { addView(scroll, LinearLayout.LayoutParams(-1, height)) }
        var generation = 0
        val dialog = PrismAlertDialog.Builder(activity)
            .setTitle(ui.tr("Game error analysis", "Анализ ошибок игры"))
            .setView(host)
            .setNegativeButton(ui.tr("Refresh", "Перепроверить"), null)
            .setPositiveButton(ui.tr("Close", "Закрыть"), null)
            .create()
        fun start() {
            val request = ++generation
            content.removeAllViews()
            content.addView(ProgressBar(activity).apply { isIndeterminate = true }, LinearLayout.LayoutParams(ui.dp(34),ui.dp(34)).apply { gravity = Gravity.CENTER; topMargin=ui.dp(16) })
            content.addView(ui.emptyState(ui.tr("Reading recent local logs…", "Чтение последних локальных логов…")))
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
            TaskExecutors.getDefault().submit {
                val result = runCatching { CrashAnalyzer.inspect(gameDir) }
                TaskExecutors.runInUIThread {
                    if (generation == request && dialog.isShowing && !activity.isDestroyed) {
                        render(ui, content, result.getOrNull(), gameDir != null)
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                        scroll.scrollTo(0, 0)
                    }
                }
            }
        }
        dialog.setOnDismissListener { generation++ }
        dialog.setOnShowListener {
            PrismAlertDialog.apply(dialog)
            if ((activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
                dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener { start() }
            start()
        }
        dialog.show()
        return dialog
    }

    private fun render(ui:DesktopUi, content: LinearLayout, results: List<CrashAnalyzer.SourceResult>?, hasInstance: Boolean) {
        content.removeAllViews()
        ui.line(content, ui.tr("Local rule-based analysis. Logs are not changed or sent anywhere. A match is a clue, not proof of the cause.", "Локальный анализ по признакам. Логи не изменяются и никуда не отправляются. Совпадение — подсказка, а не доказанная причина сбоя."))
        if (results == null) {
            content.addView(ui.emptyState(ui.tr("Could not read the logs. Try again after opening the launcher.", "Не удалось прочитать логи. Попробуйте ещё раз после открытия лаунчера.")))
            return
        }
        if (results.isEmpty()) {
            val card=ui.group(content, ui.tr("No readable logs", "Нет доступных логов"))
            ui.line(card, ui.tr("Run Minecraft once, then return to this analysis. If it exits without a log, the cause cannot be inferred.", "Запустите Minecraft и вернитесь к анализу. Если игра завершилась без лога, определить причину пока нельзя."))
            return
        }
        ui.line(content, ui.tr("Each log is checked separately. Older errors may be from a previous run.", "Каждый лог проверяется отдельно. Старые ошибки могут относиться к предыдущему запуску."))
        if (hasInstance) ui.line(content, ui.tr("The launcher’s last game run may belong to another instance.", "Последний игровой лог лаунчера может относиться к другой сборке."))
        val date = DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
        for (result in results) {
            val card = ui.group(content, sourceName(ui, result.source))
            ui.line(card, ui.tr("Modified: ", "Обновлён: ") + if(result.modifiedAt > 0) date.format(Date(result.modifiedAt)) else ui.tr("unknown", "неизвестно"))
            if(result.findings.isEmpty()) {
                card.addView(ui.text(ui.tr("Cause not determined", "Причина не определена"),14,DesktopUi.MUTED,true))
                ui.line(card, if(result.technicalLinesAvailable) ui.tr("No known specific signature. Review the most recent full log; this does not mean the game is healthy.", "Характерных признаков не найдено. Проверьте свежий полный лог; это не означает, что игра исправна.") else ui.tr("The log contains no useful technical lines in its available tail.", "В доступной части лога нет полезных технических строк."))
            }
            for (finding in result.findings) {
                val (name, advice) = explain(ui, finding)
                card.addView(ui.text(name,14,DesktopUi.TEXT,true))
                card.addView(ui.text(if(finding.confidence == Confidence.STRONG) ui.tr("Direct sign in log", "Прямой признак в логе") else ui.tr("Possible cause", "Возможная причина"),12,DesktopUi.BLUE))
                ui.line(card, advice)
                card.addView(ui.text(ui.tr("Marker: ", "Признак: ") + finding.marker,11,DesktopUi.MUTED).apply { setTextIsSelectable(true) })
                ui.rule(card)
            }
        }
    }

    private fun sourceName(ui: DesktopUi, s: Source) = when(s) {
        Source.SELECTED_GAME -> ui.tr("Selected instance • game log", "Выбранная сборка • лог игры")
        Source.SELECTED_CRASH -> ui.tr("Selected instance • crash report", "Выбранная сборка • отчёт о сбое")
        Source.LAST_GAME_RUN -> ui.tr("Launcher • last game run", "Лаунчер • последний запуск игры")
        Source.LAUNCHER_CRASH -> ui.tr("Launcher • crash log", "Лаунчер • отчёт о сбое")
        Source.LAUNCHER_LOG -> ui.tr("Launcher • recent log", "Лаунчер • последний лог")
    }

    private fun explain(ui: DesktopUi, f: CrashAnalyzer.Finding): Pair<String,String> = when(f.cause) {
        Cause.JAVA_VERSION -> ui.tr("Java version mismatch", "Несовместимая версия Java") to (f.requiredJava?.let { java -> ui.tr("A class in the log requires Java $java. ", "Класс из лога требует Java $java. ") }.orEmpty() + ui.tr("Check the instance Java runtime and its mod loader requirements. Select the compatible runtime before restarting.", "Проверьте Java в настройках сборки и требования загрузчика модов. Выберите совместимую Java перед перезапуском."))
        Cause.HEAP -> ui.tr("Java heap may be exhausted", "Не хватает памяти Java") to ui.tr("Close background apps, lower render distance or remove resource-heavy mods. If the device has free RAM, increase the Java memory limit a little; leave RAM for Android.", "Закройте фоновые приложения, уменьшите дальность прорисовки или отключите тяжёлые моды. Если есть свободная ОЗУ, немного увеличьте лимит Java; оставьте память для Android.")
        Cause.NATIVE_MEMORY -> ui.tr("Native memory or thread limit", "Нехватка нативной памяти или потоков") to ui.tr("Reduce the Java RAM allocation rather than increasing it, close background apps and reduce render resolution. Android and the graphics driver need their own memory.", "Уменьшите выделенную Java память, а не увеличивайте её, закройте фоновые приложения и снизьте разрешение. Android и графическому драйверу нужна собственная память.")
        Cause.STORAGE -> ui.tr("Not enough storage", "Не хватает места в хранилище") to ui.tr("Check free space in storage settings. Export important worlds and recordings before removing unwanted files. Retry the interrupted download.", "Проверьте свободное место в настройках хранилища. Сохраните важные миры и записи перед удалением ненужных файлов. Повторите прерванную загрузку.")
        Cause.MISSING_MOD -> ui.tr("Required mod dependency missing", "Не хватает зависимости мода") to ui.tr("Check the loader’s dependency list in the full log and install the listed compatible mod/library for this Minecraft and loader version.", "Посмотрите список зависимостей загрузчика в полном логе и установите указанную совместимую библиотеку или мод для вашей версии Minecraft и загрузчика.")
        Cause.MOD_CONFLICT -> ui.tr("Possible mod or loader incompatibility", "Несовместимость мода или загрузчика") to ui.tr("Check that your mods match the instance Minecraft and loader version. Disable a recently added mod one at a time; keep a copy of the world before experimenting.", "Проверьте соответствие модов версии Minecraft и загрузчика. Отключайте недавно добавленные моды по одному; сохраните копию мира перед проверкой.")
        Cause.GRAPHICS -> ui.tr("Graphics initialization or shader error", "Ошибка графики или шейдеров") to ui.tr("Try without shader packs first. Restart with another compatible renderer/driver in instance settings. Change one option at a time; new Minecraft backend support may be experimental.", "Сначала попробуйте без шейдерпаков. Затем перезапустите игру с другим совместимым рендерером или драйвером в настройках сборки. Меняйте по одному параметру; новый графический бэкенд может быть экспериментальным.")
        Cause.NATIVE_CRASH -> ui.tr("Native process crashed", "Сбой нативного процесса") to ui.tr("A native crash is recorded, but the offending library is not established by this sign. Try another compatible renderer and a clean instance, then compare the latest logs.", "Зафиксирован нативный сбой, но по этому признаку нельзя определить проблемную библиотеку. Проверьте другой совместимый рендерер и чистую сборку, затем сравните свежие логи.")
        Cause.NETWORK -> ui.tr("Possible connection problem", "Возможная проблема подключения") to ui.tr("Check the connection and device date/time, then retry. If downloading a specific file fails again, confirm the official provider is reachable; do not disable certificate checks.", "Проверьте интернет и дату/время телефона, затем повторите попытку. Если файл снова не скачивается, проверьте доступность официального источника; не отключайте проверку сертификатов.")
        Cause.DAMAGED_FILE -> ui.tr("Possibly damaged archive or download", "Возможно, повреждён архив или загрузка") to ui.tr("Identify the failing file in the log and re-download it from its official provider. Do not remove saves, worlds or unrelated files.", "Определите проблемный файл по логу и скачайте его заново из официального источника. Не удаляйте миры, сохранения и другие файлы.")
        Cause.OTHER -> ui.tr("Unknown cause", "Неизвестная причина") to ui.tr("Review the full log.", "Проверьте полный лог.")
    }
}
