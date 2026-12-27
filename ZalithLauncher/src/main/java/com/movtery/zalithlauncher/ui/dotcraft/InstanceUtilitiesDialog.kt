package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Real world utilities. Archives are private until the user explicitly exports through Android's file picker. */
class InstanceUtilitiesDialog : DialogFragment() {
    companion object {
        const val RESULT = "prism-instance-utilities"
        const val TAG = "PrismInstanceUtilities"
        private val mutationRunning = AtomicBoolean()

        fun show(owner: Fragment, gameDir: File, selectedWorld: String? = null, storage: Boolean = false) {
            if (owner.parentFragmentManager.findFragmentByTag(TAG) != null) return
            InstanceUtilitiesDialog().apply {
                arguments = Bundle().apply {
                    putString("gameDir", gameDir.absolutePath)
                    putString("selectedWorld", selectedWorld)
                    putBoolean("storage", storage)
                }
            }.show(owner.parentFragmentManager, TAG)
        }
    }

    private lateinit var ui: DesktopUi
    private lateinit var container: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var gameDir: File
    private lateinit var backupDir: File
    private var selectedWorld: String? = null
    private var selectedArchive: String? = null
    private var pendingExport: String? = null
    private var storage = false
    private var busy = false
    private var storageResult: Map<String, WorldArchives.Usage>? = null
    private var statusText: String? = null

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val fileName = pendingExport
        pendingExport = null
        if (uri != null && fileName != null) {
            val file = WorldArchives.listBackups(backupDir).firstOrNull { it.name == fileName }
            val resolver = requireContext().applicationContext.contentResolver
            if (file != null) work(tr("Exporting backup…", "Экспорт копии…"), requiresIdle = false, action = {
                resolver.openOutputStream(uri, "w")?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: throw IOException("Cannot open destination")
                file
            }) { statusText = tr("Backup exported.", "Копия экспортирована.") }
        }
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) promptRestore(importUri = uri)
    }

    private fun tr(en: String, ru: String) = ui.tr(en, ru)
    private fun contextReady() = isAdded && dialog?.isShowing == true
    private fun size(bytes: Long) = Formatter.formatFileSize(requireContext(), bytes)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        gameDir = File(requireArguments().getString("gameDir") ?: error("No game directory"))
        backupDir = WorldArchives.backupDirectory(requireContext(), gameDir)
        selectedWorld = savedInstanceState?.getString("selectedWorld") ?: arguments?.getString("selectedWorld")
        selectedArchive = savedInstanceState?.getString("selectedArchive")
        pendingExport = savedInstanceState?.getString("pendingExport")
        storage = savedInstanceState?.getBoolean("storage") ?: requireArguments().getBoolean("storage")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selectedWorld", selectedWorld)
        outState.putString("selectedArchive", selectedArchive)
        outState.putString("pendingExport", pendingExport)
        outState.putBoolean("storage", storage)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        ui = DesktopUi(requireContext())
        container = ui.col().apply { setPadding(ui.dp(14), ui.dp(8), ui.dp(14), 0) }
        val scroll = ScrollView(requireContext()).apply {
            isFillViewport = false
            addView(container, FrameLayout.LayoutParams(-1, -2))
        }
        // Keep the content and the close button reachable on both landscape and portrait.
        val usable = resources.displayMetrics.heightPixels - ui.dp(118)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, usable.coerceIn(ui.dp(140), ui.dp(520)))
        val host = ui.col().apply { addView(scroll, scroll.layoutParams) }
        render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Instance utilities", "Инструменты сборки"))
            .setView(host)
            .setNegativeButton(tr("Close", "Закрыть")) { _, _ -> }
            .create().also { dlg ->
                dlg.setOnShowListener {
                    PrismAlertDialog.apply(dlg)
                    if (storage && storageResult == null) loadStorage()
                    dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
                        if (!busy) dismiss()
                    }
                }
            }
    }

    private fun render() {
        container.removeAllViews()
        val tabs = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
        val tabHeight = ui.dp(42)
        fun tab(label: String, selected: Boolean, click: () -> Unit) =
            ui.text(label, 13, if (selected) DesktopUi.BLUE else DesktopUi.MUTED, selected).apply {
                gravity = Gravity.CENTER
                isSelected = selected
                isFocusable = true
                background = ui.clickBox(if (selected) DesktopUi.SELECT else DesktopUi.PANEL,
                    if (selected) DesktopUi.BLUE else DesktopUi.EDGE)
                setOnClickListener { if (!busy) click() }
            }
        tabs.addView(tab(tr("World backups", "Копии миров"), !storage) {
            storage = false; render()
        }, LinearLayout.LayoutParams(0, tabHeight, 1f))
        tabs.addView(tab(tr("Storage", "Хранилище"), storage) {
            storage = true; render(); loadStorage()
        }, LinearLayout.LayoutParams(0, tabHeight, 1f).apply { marginStart = ui.dp(6) })
        container.addView(tabs, LinearLayout.LayoutParams(-1, -2))
        ui.rule(container)
        body = ui.col()
        container.addView(body, LinearLayout.LayoutParams(-1, -2))
        if (busy) {
            body.addView(ProgressBar(requireContext()).apply { isIndeterminate = true }, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { gravity = Gravity.CENTER; topMargin = ui.dp(20) })
            body.addView(ui.emptyState(statusText.orEmpty()))
            return
        }
        statusText?.let { body.addView(ui.text(it, 13, DesktopUi.GREEN).apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) }) }
        if (storage) drawStorage() else drawBackups()
    }

    private fun drawBackups() {
        val worlds = WorldArchives.listWorlds(gameDir)
        val world = worlds.firstOrNull { it.name == selectedWorld } ?: worlds.firstOrNull()
        selectedWorld = world?.name
        val g = ui.group(body, tr("Create a backup", "Создать копию"))
        val chooser = ui.button(world?.name ?: tr("No worlds found", "Миры не найдены")) {
            if (worlds.isNotEmpty()) PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Choose world", "Выберите мир"))
                .setItems(worlds.map { it.name }.toTypedArray()) { _, i -> selectedWorld = worlds[i].name; render() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }.apply { isEnabled = worlds.isNotEmpty(); contentDescription = tr("Choose world", "Выберите мир") }
        ui.settingRow(g, tr("World", "Мир"), chooser, 240)
        ui.addButton(g, tr("Create ZIP backup", "Создать ZIP-копию"), true) {
            val name = selectedWorld ?: return@addButton
            PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Back up world?", "Создать копию мира?"))
                .setMessage("$name\n" + tr("Minecraft must be closed. This creates a separate ZIP archive.", "Minecraft должен быть закрыт. Будет создан отдельный ZIP-архив."))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(tr("Create", "Создать")) { _, _ ->
                    val idle = idleCheck()
                    work(tr("Backing up world…", "Создание копии мира…"), action = {
                        WorldArchives.createBackup(gameDir, name, backupDir, idle)
                    }) { archive -> selectedArchive = archive.name; statusText = tr("Backup created: ", "Копия создана: ") + archive.name; storageResult = null }
                }.show()
        }.isEnabled = world != null
        ui.line(g, tr("Close Minecraft first. The original world stays untouched.",
            "Сначала закройте Minecraft. Исходный мир не изменяется."))

        val copies = WorldArchives.listBackups(backupDir)
        val copy = copies.firstOrNull { it.name == selectedArchive } ?: copies.firstOrNull()
        selectedArchive = copy?.name
        val saved = ui.group(body, tr("Saved backups", "Сохранённые копии"))
        ui.line(saved, tr("Backups are kept in this application's private storage. Export a ZIP to keep a copy outside the app.",
            "Копии хранятся внутри приложения. Экспортируйте ZIP, чтобы сохранить копию отдельно от него."))
        val copyButton = ui.button(copy?.name ?: tr("No backups yet", "Копий пока нет")) {
            if (copies.isNotEmpty()) PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Choose backup", "Выберите копию"))
                .setItems(copies.map { "${it.name} · ${size(it.length())}" }.toTypedArray()) { _, i ->
                    selectedArchive = copies[i].name; render()
                }.setNegativeButton(android.R.string.cancel, null).show()
        }.apply { isEnabled = copies.isNotEmpty(); contentDescription = tr("Choose backup", "Выберите копию") }
        ui.settingRow(saved, tr("Backup (${copies.size})", "Копия (${copies.size})"), copyButton, 250)
        copy?.let { ui.line(saved, size(it.length())) }
        ui.addButton(saved, tr("Restore as new world", "Восстановить отдельный мир"), true) { promptRestore() }.isEnabled = copy != null
        ui.addButton(saved, tr("Export ZIP", "Экспорт ZIP")) {
            copy?.let { pendingExport = it.name; exportLauncher.launch(it.name) }
        }.isEnabled = copy != null
        ui.addButton(saved, tr("Restore from ZIP file…", "Восстановить из ZIP…")) { importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
        ui.line(saved, tr("Restoring always creates a new world. Existing worlds are never replaced.", "При восстановлении всегда создаётся новый мир. Существующие миры не заменяются."))
    }

    private fun promptRestore(importUri: Uri? = null) {
        val archive = if (importUri == null) WorldArchives.listBackups(backupDir).firstOrNull { it.name == selectedArchive } else null
        if (archive == null && importUri == null) return
        val input = ui.edit(tr("New world folder", "Имя папки нового мира"),
            selectedWorld?.let { "$it - copy" } ?: if (archive == null) tr("Restored world", "Восстановленный мир") else archive.nameWithoutExtension + " - copy")
        PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Restore a copy", "Восстановить копию"))
            .setMessage(tr("Minecraft must be closed. A new world folder will be created; nothing will be overwritten.", "Minecraft должен быть закрыт. Будет создана новая папка мира, ничего не перезаписывается."))
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Restore copy", "Восстановить")) { _, _ ->
                val name = input.text.toString()
                val app = requireContext().applicationContext
                val idle = idleCheck()
                work(tr("Restoring world…", "Восстановление мира…"), action = {
                    val stream = if (archive != null) archive.inputStream() else app.contentResolver.openInputStream(importUri!!)
                        ?: throw IOException("Cannot open ZIP")
                    stream.use { WorldArchives.restoreCopy(gameDir, it, name, idle) }
                }) { restored ->
                    selectedWorld = restored.name
                    statusText = tr("New world created: ", "Создан новый мир: ") + restored.name
                    storageResult = null
                    // Notify the real instance editor to refresh its worlds list after copying.
                    parentFragmentManager.setFragmentResult(RESULT, Bundle().apply { putBoolean("refresh", true) })
                }
            }.show()
    }

    private fun drawStorage() {
        val g = ui.group(body, tr("Game folder", "Папка игры"))
        ui.line(g, gameDir.absolutePath)
        ui.line(g, tr("Shared game folders may contain data used by other instances.", "Общие папки могут содержать данные других сборок."))
        val results = storageResult
        if (results == null) ui.line(g, tr("Measure storage usage to see the sizes of worlds and content.", "Измерьте объём миров и контента."))
        else {
            val total = results.values.fold(0L) { acc, usage -> if (Long.MAX_VALUE - acc < usage.bytes) Long.MAX_VALUE else acc + usage.bytes }
            ui.valueRow(g, tr("Total listed folders", "Всего в указанных папках"), size(total))
            ui.valueRow(g, tr("Free on game storage", "Свободно на диске игры"), size(gameDir.usableSpace))
        }
        ui.addButton(g, tr("Open game folder", "Открыть папку игры")) { openFolder("game") }
        val folders = ui.group(body, tr("Storage overview", "Обзор хранилища"))
        val labels = mapOf("saves" to tr("Worlds","Миры"), "mods" to tr("Mods","Моды"), "resourcepacks" to tr("Resource packs","Ресурспаки"),
            "shaderpacks" to tr("Shader packs","Шейдеры"), "screenshots" to tr("Screenshots","Скриншоты"),
            "logs" to tr("Logs","Журналы"), "backups" to tr("World backups","Копии миров"))
        labels.forEach { (key, label) ->
            val u = results?.get(key)
            val summary = if (u == null) "—" else "${size(u.bytes)} · ${u.files}" + if (u.skipped > 0) " *" else ""
            val button = ui.button(summary + "  ›") { openFolder(key) }
            ui.settingRow(folders, label, button, 210)
        }
        ui.addButton(folders, tr("Refresh sizes", "Обновить размеры")) { loadStorage() }
        ui.line(folders, tr("Nothing is deleted. * Inaccessible or linked files were skipped.", "Ничего не удаляется. * Недоступные файлы и ссылки пропущены."))
    }

    private fun loadStorage() {
        work(tr("Calculating sizes…", "Расчёт размеров…"), requiresIdle = false, action = {
            val stats = WorldArchives.storageFolders.keys.associateWith { WorldArchives.usage(File(gameDir, it)) }.toMutableMap()
            stats["backups"] = WorldArchives.usage(backupDir)
            stats.toMap()
        }) { storageResult = it; statusText = null }
    }

    private fun openFolder(key: String) {
        if (busy) return
        parentFragmentManager.setFragmentResult(RESULT, Bundle().apply { putString("folder", key) })
        dismiss()
    }

    /** Throttle expensive process enumeration while still catching a new :game process during large copies. */
    private fun idleCheck(): () -> Unit {
        val app = requireContext().applicationContext
        var lastCheck = 0L
        return {
            val now = android.os.SystemClock.elapsedRealtime()
            if (lastCheck == 0L || now - lastCheck >= 400L) {
                WorldArchives.requireGameStopped(app)
                lastCheck = now
            }
        }
    }

    private fun <T> work(message: String, requiresIdle: Boolean = true, action: () -> T, done: (T) -> Unit) {
        if (busy) return
        val app = requireContext().applicationContext
        if (requiresIdle && !mutationRunning.compareAndSet(false, true)) {
            showFailure(tr("Another world operation is already running.", "Другая операция с миром уже выполняется."))
            return
        }
        busy = true
        statusText = message
        isCancelable = false
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
        render()
        val record = WorldArchives.PROGRESS_KEY + if (requiresIdle) "" else "-read-" + java.util.UUID.randomUUID()
        ProgressKeeper.submitProgress(record, 0, R.string.prism_world_utility_working)
        Thread {
            val result = runCatching {
                if (requiresIdle) WorldArchives.requireGameStopped(app)
                action()
            }
            Handler(Looper.getMainLooper()).post {
                if (requiresIdle) mutationRunning.set(false)
                ProgressKeeper.submitProgress(record, -1, -1)
                if (contextReady()) {
                    busy = false
                    isCancelable = true
                    (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                    statusText = null
                    result.onSuccess(done).onFailure { showFailure(it.message.orEmpty()) }
                    render()
                }
            }
        }.apply { name = "Prism world utility"; start() }
    }

    private fun showFailure(message: String) {
        val instruction = tr("The operation was stopped safely. Check that the game is fully closed and the storage is available.", "Операция безопасно остановлена. Убедитесь, что Minecraft полностью закрыт и хранилище доступно.")
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Operation not completed", "Операция не завершена"))
            .setMessage(instruction + if (message.isBlank()) "" else "\n\n" + message)
            .setPositiveButton(android.R.string.ok, null).show()
    }
}
