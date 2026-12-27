package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.text.format.Formatter
import android.view.Gravity
import android.widget.CheckBox
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.storage.StorageHealth
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.IOException

/** User-confirmed cleanup of reproducible launcher cache, not of instances or Android storage. */
class PrismStorageHealthDialog : DialogFragment() {
    companion object {
        const val TAG = "PrismStorageHealth"
        fun show(owner: Fragment) {
            if (owner.parentFragmentManager.findFragmentByTag(TAG) == null)
                PrismStorageHealthDialog().show(owner.parentFragmentManager, TAG)
        }
    }

    private lateinit var ui: DesktopUi
    private lateinit var content: LinearLayout
    private lateinit var refreshButton: Button
    private lateinit var cleanButton: Button
    private val selected = mutableSetOf<StorageHealth.Category>()
    private var state: State? = null
    private var busy = false
    private var status: String? = null
    private data class State(val snapshot: StorageHealth.Snapshot, val free: Long?, val total: Long?)

    private fun tr(en: String, ru: String) = ui.tr(en, ru)
    private fun size(bytes: Long) = Formatter.formatFileSize(requireContext(), bytes)
    private fun label(category: StorageHealth.Category) = when (category) {
        StorageHealth.Category.LOADER_METADATA -> tr("Loader metadata", "Метаданные загрузчиков")
        StorageHealth.Category.ADDON_METADATA -> tr("Mod and add-on metadata", "Метаданные модов и дополнений")
        StorageHealth.Category.EXTRACTED_NATIVE_LIBRARIES -> tr("Extracted native libraries", "Распакованные нативные библиотеки")
        StorageHealth.Category.LWJGL_TEMP -> tr("Temporary LWJGL extracts", "Временные файлы LWJGL")
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        ui = DesktopUi(requireContext())
        content = ui.col().apply { setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8)) }
        val scroll = ui.scrolling(content)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels - ui.dp(170)).coerceIn(ui.dp(160), ui.dp(510)))
        val host = ui.col().apply {
            addView(scroll, scroll.layoutParams)
            val toolbar = ui.row().apply {
                setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(4))
                gravity = Gravity.CENTER_VERTICAL
            }
            refreshButton = ui.button(tr("Refresh", "Обновить")) { refresh() }
            cleanButton = ui.button("", true) { state?.let { confirm(it.snapshot) } }
            toolbar.addView(refreshButton, LinearLayout.LayoutParams(0, ui.dp(42), 1f))
            toolbar.addView(cleanButton, LinearLayout.LayoutParams(0, ui.dp(42), 2f).apply { marginStart = ui.dp(6) })
            addView(toolbar)
        }
        render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Storage health", "Хранилище и очистка"))
            .setView(host)
            .setNegativeButton(tr("Close", "Закрыть"), null)
            .create().also { dlg ->
                dlg.setOnShowListener {
                    PrismAlertDialog.apply(dlg)
                    dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { if (!busy) dismiss() }
                    refresh()
                }
            }
    }

    private fun render() {
        content.removeAllViews()
        refreshButton.isEnabled = !busy
        updateSelection()
        if (busy) {
            content.addView(ProgressBar(requireContext()).apply { isIndeterminate = true },
                LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)).apply { gravity = Gravity.CENTER; topMargin = ui.dp(12) })
            content.addView(ui.emptyState(status.orEmpty()))
            return
        }
        status?.let { ui.line(content, it) }
        val g = ui.group(content, tr("Device storage • app volume", "Хранилище устройства • раздел приложения"))
        val stats = state
        val unknown = tr("Unavailable", "Недоступно")
        ui.valueRow(g, tr("Available space", "Свободно"), stats?.free?.let(::size) ?: unknown)
        ui.valueRow(g, tr("Volume capacity", "Ёмкость раздела"), stats?.total?.let(::size) ?: unknown)
        if (stats?.free != null && stats.total != null && stats.total > 0) {
            val used = ((1.0 - stats.free.toDouble() / stats.total.toDouble()) * 1000).toInt().coerceIn(0, 1000)
            g.addView(ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progress = used
                progressTintList = ColorStateList.valueOf(DesktopUi.BLUE)
                progressBackgroundTintList = ColorStateList.valueOf(DesktopUi.EDGE)
                contentDescription = tr("Occupied volume: ", "Занято на разделе: ") + "${used / 10}%"
            }, LinearLayout.LayoutParams(-1, ui.dp(10)))
            ui.line(g, tr("Occupied: ", "Занято: ") + "${used / 10}%" + tr(" • entire volume", " • весь раздел"))
        }
        val caches = ui.group(content, tr("Regenerable cache", "Восстанавливаемый кэш"))
        if (stats != null) {
            stats.snapshot.categories.forEach { (category, usage) ->
                val row = CheckBox(requireContext()).apply {
                    text = label(category) + "\n" + size(usage.bytes) + "  ·  " + usage.files + tr(" files", " файл(ов)") +
                        (if (usage.skipped > 0 || usage.incomplete) "\n" + tr("Partial scan; unsafe or unreadable entries left untouched.", "Частичный подсчёт; небезопасные или недоступные файлы не затрагиваются.") else "")
                    setTextColor(DesktopUi.TEXT)
                    textSize = 13f
                    buttonDrawable = requireContext().getDrawable(R.drawable.dc_qt_check)
                    buttonTintList = null
                    compoundDrawablePadding = ui.dp(8)
                    setPadding(ui.dp(2), ui.dp(7), ui.dp(2), ui.dp(7))
                    isEnabled = usage.files > 0
                    isChecked = category in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(category) else selected.remove(category)
                        updateSelection()
                    }
                }
                caches.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
        } else ui.line(caches, tr("Refresh to measure cache.", "Обновите данные для подсчёта кэша."))
        ui.line(caches, tr("Only the four listed cache directories are eligible. Worlds, mods, libraries, Java runtimes, backups, accounts, API keys and downloads are untouched. Files can be rebuilt on demand; metadata may need an internet connection.",
            "Очищаются только четыре указанные папки кэша. Миры, моды, библиотеки, Java, копии, аккаунты, API-ключи и загрузки не затрагиваются. Файлы будут восстановлены при необходимости; метаданные могут потребовать интернета."))
    }

    private fun updateSelection() {
        val usages = selected.mapNotNull { state?.snapshot?.categories?.get(it) }
        val bytes = usages.fold(0L) { total, usage -> if (Long.MAX_VALUE - total < usage.bytes) Long.MAX_VALUE else total + usage.bytes }
        cleanButton.text = tr("Clean selected • ", "Очистить выбранное • ") + size(bytes)
        cleanButton.isEnabled = !busy && usages.any { it.files > 0 }
    }

    private fun refresh() {
        if (busy) return
        val app = requireContext().applicationContext
        selected.clear()
        execute(tr("Measuring cache…", "Подсчёт кэша…"), work = {
            val snapshot = StorageHealth.scan(app.cacheDir)
            val stat = runCatching { StatFs(app.cacheDir.absolutePath) }.getOrNull()
            State(snapshot, stat?.availableBytes, stat?.totalBytes)
        }) { state = it; status = null }
    }

    private fun confirm(snapshot: StorageHealth.Snapshot) {
        if (busy) return
        val approved = selected.toSet()
        if (approved.isEmpty()) return
        val lines = approved.map { category ->
            val usage = snapshot.categories.getValue(category)
            "${label(category)}: ${size(usage.bytes)} · ${usage.files}"
        }
        PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Clean these cache files?", "Очистить эти файлы кэша?"))
            .setMessage(lines.joinToString("\n") + "\n\n" + tr("Minecraft and all launcher tasks must be closed. The selected cache may be regenerated or downloaded again. No world or settings will be deleted.",
                "Закройте Minecraft и все задачи лаунчера. Выбранный кэш может потребовать восстановления или повторной загрузки. Миры и настройки не удаляются."))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Clean", "Очистить")) { _, _ -> clean(snapshot, approved) }
            .show()
    }

    private fun clean(snapshot: StorageHealth.Snapshot, approved: Set<StorageHealth.Category>) {
        if (busy) return
        val app = requireContext().applicationContext
        val reserved = synchronized(ProgressKeeper::class.java) {
            if (ProgressKeeper.hasOngoingTasks()) false else {
                ProgressKeeper.submitProgress(StorageHealth.PROGRESS_KEY, 0, R.string.prism_storage_cleaning)
                true
            }
        }
        if (!reserved) {
            status = tr("Wait for active launcher tasks to finish.", "Дождитесь завершения активных задач лаунчера.")
            render()
            return
        }
        var lastGameCheck = -1L
        fun idle() {
            if (ProgressKeeper.snapshot().any { it.key != StorageHealth.PROGRESS_KEY })
                throw IOException("Another launcher task started")
            val now = SystemClock.elapsedRealtime()
            if (lastGameCheck < 0 || now - lastGameCheck >= 250L) {
                WorldArchives.requireGameStopped(app)
                lastGameCheck = now
            }
        }
        selected.clear()
        execute(tr("Cleaning selected files…", "Очистка выбранных файлов…"), reserved = true, work = {
            val result = StorageHealth.clean(app.cacheDir, snapshot, approved, ::idle)
            val updated = runCatching {
                val fresh = StorageHealth.scan(app.cacheDir)
                val stat = runCatching { StatFs(app.cacheDir.absolutePath) }.getOrNull()
                State(fresh, stat?.availableBytes, stat?.totalBytes)
            }.getOrNull()
            result to updated
        }) { (result, updated) ->
            state = updated
            status = tr("Deleted files: ", "Удалено файлов: ") + result.files + " • " + size(result.bytes) +
                tr(" (logical file size)", " (логический размер файлов)") +
                (if (result.skipped > 0) "\n" + tr("Changed or inaccessible files skipped: ", "Изменённые или недоступные файлы пропущены: ") + result.skipped else "") +
                (if (result.stopped) "\n" + tr("Stopped safely. Close the game and finish launcher tasks first.", "Очистка остановлена. Закройте игру и дождитесь завершения задач лаунчера.") else "")
        }
    }

    private fun <T> execute(message: String, reserved: Boolean = false, work: () -> T, done: (T) -> Unit) {
        busy = true
        status = message
        isCancelable = false
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
        render()
        Thread {
            val result = runCatching(work)
            Handler(Looper.getMainLooper()).post {
                if (reserved) ProgressKeeper.submitProgress(StorageHealth.PROGRESS_KEY, -1, -1)
                if (isAdded && dialog?.isShowing == true) {
                    busy = false
                    isCancelable = true
                    (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                    result.onSuccess(done).onFailure {
                        state = null
                        status = tr("Storage operation unavailable; refresh and try again.", "Операция недоступна; обновите данные и повторите попытку.")
                    }
                    render()
                }
            }
        }.apply { name = "Prism storage health"; start() }
    }
}
