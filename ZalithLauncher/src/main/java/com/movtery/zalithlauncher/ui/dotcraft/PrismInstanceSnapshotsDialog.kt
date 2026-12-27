package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.Gravity
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.customprofilepath.ProfilePathHome
import com.movtery.zalithlauncher.feature.transfer.InstanceSnapshots
import com.movtery.zalithlauncher.feature.transfer.PortableTransfer
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File
import java.io.IOException
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/** Snapshots survive deletion/rename of an instance. Restore never mutates the original. */
class PrismInstanceSnapshotsDialog : DialogFragment() {
    companion object {
        const val TAG = "PrismInstanceSnapshots"
        const val PROGRESS_KEY = "prism-instance-snapshots"
        private val working = AtomicBoolean()
        fun show(owner: Fragment, version: Version?) {
            val fm = owner.parentFragmentManager
            if (fm.findFragmentByTag(TAG) != null) return
            PrismInstanceSnapshotsDialog().apply {
                arguments = Bundle().apply {
                    putString("name", version?.getVersionName())
                    putString("root", version?.getVersionsFolder())
                }
            }.show(fm, TAG)
        }
    }

    private lateinit var ui: DesktopUi
    private lateinit var body: LinearLayout
    private lateinit var root: File
    private var selectedFile: String? = null
    private var pendingExport: String? = null
    private var worlds = false
    private var busy = false
    private var status: String? = null
    private fun tr(en: String, ru: String) = ui.tr(en, ru)
    private fun current(): Version? = runCatching { VersionsManager.getVersions().firstOrNull {
        it.isValid() && it.getVersionName() == arguments?.getString("name") &&
            it.getVersionsFolder() == arguments?.getString("root") &&
            File(it.getVersionsFolder()).canonicalFile == File(ProfilePathHome.getVersionsHome()).canonicalFile
    } }.getOrNull()

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val name = pendingExport
        pendingExport = null
        if (uri != null && name != null) {
            val app = requireContext().applicationContext
            work(tr("Exporting snapshot…", "Экспорт снимка…"), needsIdle = false, action = {
                (app.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Cannot open destination")).use {
                    InstanceSnapshots.export(root, name, it)
                }
            }) { tr("Snapshot copied to the selected document provider.", "Снимок передан выбранному провайдеру файлов.") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = File(requireContext().filesDir, "instance-snapshots")
        worlds = savedInstanceState?.getBoolean("worlds") ?: false
        selectedFile = savedInstanceState?.getString("selected")
        pendingExport = savedInstanceState?.getString("export")
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("worlds", worlds)
        outState.putString("selected", selectedFile)
        outState.putString("export", pendingExport)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        ui = DesktopUi(requireContext())
        body = ui.col().apply { setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(8)) }
        val scroller = ScrollView(requireContext()).apply { addView(body, FrameLayout.LayoutParams(-1, -2)) }
        val available = resources.displayMetrics.heightPixels - ui.dp(118)
        val wrapper = ui.col().apply {
            addView(scroller, LinearLayout.LayoutParams(-1, available.coerceIn(ui.dp(140), ui.dp(480))))
        }
        render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Instance snapshots", "Снимки сборок"))
            .setView(wrapper).setNegativeButton(tr("Close", "Закрыть"), null).create().also { dlg ->
                dlg.setOnShowListener {
                    PrismAlertDialog.apply(dlg)
                    dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener { if (!busy) dismiss() }
                }
            }
    }

    private fun render() {
        body.removeAllViews()
        if (busy) {
            body.addView(ProgressBar(requireContext()).apply { isIndeterminate = true }, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply {
                gravity = Gravity.CENTER; topMargin = ui.dp(20)
            })
            body.addView(ui.emptyState(status.orEmpty()))
            return
        }
        status?.let { body.addView(ui.text(it, 13, DesktopUi.GREEN).apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) }) }
        val create = ui.group(body, tr("Create rollback point", "Создать точку восстановления"))
        val instance = current()
        ui.line(create, instance?.getVersionName() ?: tr("Select a source instance in the main window.", "Выберите исходную сборку в главном окне."))
        ui.line(create, tr("Saves version metadata, available game JAR, mods (including disabled), configuration and scripts, resource/shader packs and supported game settings. No account data; known credential files are omitted. Mods may still contain private data.",
            "Сохраняются данные версии, JAR игры при наличии, моды (в том числе отключённые), конфиги и скрипты, ресурспаки/шейдеры и поддерживаемые игровые настройки. Учётные данные не копируются; известные файлы с паролями пропускаются. Сторонние моды могут содержать личные данные."))
        val isolated = instance?.isIsolation() == true
        if (instance != null && !isolated) ui.line(create, tr("Snapshots require isolation so shared mods and worlds are not captured by mistake.", "Для снимка нужна изоляция сборки, чтобы случайно не захватить общие моды и миры."))
        create.addView(CheckBox(requireContext()).apply {
            text = tr("Include world saves (larger archive)", "Включить сохранения миров (архив больше)")
            textSize = 13f; setTextColor(DesktopUi.TEXT); buttonDrawable = requireContext().getDrawable(R.drawable.dc_qt_check)
            buttonTintList = null; minimumHeight = ui.dp(38); isEnabled = isolated; isChecked = isolated && worlds
            setOnCheckedChangeListener { _, checked -> worlds = checked }
        })
        ui.addButton(create, tr("Create snapshot", "Создать снимок"), true) { makeSnapshot() }.isEnabled = isolated
        ui.line(create, tr("Create a snapshot before changing mods or updating your modpack. Minecraft must be closed.", "Создайте снимок перед изменением модов или обновлением модпака. Minecraft должен быть закрыт."))
        val saved = ui.group(body, tr("Saved snapshots", "Сохранённые снимки"))
        val listed = runCatching { InstanceSnapshots.list(root) }
        val items = listed.getOrDefault(emptyList())
        listed.exceptionOrNull()?.let { ui.line(saved, tr("Snapshot directory is unavailable.", "Папка снимков недоступна.")) }
        val chosen = items.firstOrNull { it.name == selectedFile } ?: items.firstOrNull()
        selectedFile = chosen?.name
        fun summary(item: InstanceSnapshots.Saved) = "${item.name}\n${Formatter.formatFileSize(requireContext(), item.size)} · ${DateFormat.getDateFormat(requireContext()).format(Date(item.modified))} ${DateFormat.getTimeFormat(requireContext()).format(Date(item.modified))}"
        val select = ui.button(chosen?.name ?: tr("No snapshots", "Снимков нет")) {
            if (items.isNotEmpty()) PrismAlertDialog.Builder(requireContext()).setTitle(tr("Choose snapshot", "Выберите снимок"))
                .setItems(items.map(::summary).toTypedArray()) { _, i -> selectedFile = items[i].name; render() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }.apply { isEnabled = items.isNotEmpty(); contentDescription = tr("Choose snapshot", "Выберите снимок") }
        ui.settingRow(saved, tr("Snapshot (${items.size})", "Снимок (${items.size})"), select, 230)
        chosen?.let { ui.line(saved, summary(it).substringAfter('\n')) }
        ui.line(saved, tr("All snapshots are local app storage, including snapshots of removed instances. Restoration creates a new isolated instance with a snapshot suffix, leaving the current instance and its worlds unchanged.",
            "Все снимки находятся в локальном хранилище приложения, включая снимки удалённых сборок. Восстановление создаёт отдельную изолированную сборку с суффиксом snapshot, не изменяя текущую сборку и её миры."))
        ui.addButton(saved, tr("Restore as isolated instance", "Восстановить отдельную сборку"), true) { restore() }.isEnabled = chosen != null
        ui.addButton(saved, tr("Export to a file or cloud…", "Экспорт в файл или облако…")) {
            chosen?.let { pendingExport = it.name; exportLauncher.launch(it.name) }
        }.isEnabled = chosen != null
        ui.addButton(saved, tr("Delete selected snapshot", "Удалить выбранный снимок")) { remove() }.isEnabled = chosen != null
        ui.line(saved, tr("An exported snapshot can also be imported through the cloud transfer dialog on another phone. Cloud upload status is managed by your provider.",
            "Экспортированный снимок можно импортировать через окно переноса из облака на другом телефоне. Статус облачной загрузки показывает выбранный провайдер."))
    }

    private fun makeSnapshot() {
        val version = current()?.takeIf { it.isIsolation() } ?: return
        val source = PortableTransfer.Source(version.getVersionName(), version.getVersionPath(), version.getGameDir(),
            includeWorlds = worlds, includeConfig = true, graphicsProfile = version.getVersionConfig().getGraphicsProfile())
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Create snapshot?", "Создать снимок?"))
            .setMessage(version.getVersionName() + "\n" + tr("This creates a separate ZIP archive and can require substantial free storage. The existing instance stays unchanged.",
                "Будет создан отдельный ZIP-архив; может потребоваться много свободного места. Исходная сборка не изменяется."))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Create", "Создать")) { _, _ ->
                work(tr("Creating snapshot…", "Создание снимка…"), action = { idle -> InstanceSnapshots.create(root, source, idle) }) { result ->
                    selectedFile = result.name
                    tr("Snapshot created: ${result.name}", "Снимок создан: ${result.name}")
                }
            }.show()
    }

    private fun restore() {
        val name = selectedFile ?: return
        val target = File(ProfilePathHome.getVersionsHome())
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Restore isolated copy?", "Восстановить отдельную копию?"))
            .setMessage(name + "\n" + tr("Creates a new instance from the saved mods/configuration, and optional included worlds. The active instance will not be overwritten. Minecraft must be closed.",
                "Создаёт новую сборку из сохранённых модов и конфигов, а также миров, если они были включены. Текущая сборка не перезаписывается. Minecraft должен быть закрыт."))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Restore", "Восстановить")) { _, _ ->
                work(tr("Restoring snapshot…", "Восстановление снимка…"), action = { idle -> InstanceSnapshots.restoreCopy(root, name, target, idle) }) { result ->
                    tr("New instance: ${result.name}", "Создана отдельная сборка: ${result.name}")
                }
            }.show()
    }

    private fun remove() {
        val name = selectedFile ?: return
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Delete snapshot?", "Удалить снимок?"))
            .setMessage(name + "\n" + tr("Only this local archive is deleted. Game files and exported copies remain unchanged.",
                "Будет удалён только этот локальный архив. Игровые файлы и экспортированные копии не изменяются."))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(tr("Delete", "Удалить")) { _, _ ->
                work(tr("Deleting snapshot…", "Удаление снимка…"), needsIdle = false, action = { InstanceSnapshots.delete(root, name) }) {
                    selectedFile = null; tr("Snapshot deleted.", "Снимок удалён.")
                }
            }.show()
    }

    private fun failure(message: String) {
        if (!isAdded) return
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Operation not completed", "Операция не завершена"))
            .setMessage(tr("Check free storage, close Minecraft and wait for other tasks. On export failure the chosen cloud/local file may be incomplete.",
                "Проверьте свободное место, закройте Minecraft и дождитесь завершения задач. При сбое экспорта выбранный файл может быть неполным.") + "\n\n" + message.take(400))
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun <T> work(label: String, needsIdle: Boolean = true, action: (() -> Unit) -> T, done: (T) -> String) {
        if (busy || ProgressKeeper.hasOngoingTasks() || !working.compareAndSet(false, true)) {
            failure(tr("Another task is running.", "Выполняется другая задача.")); return
        }
        val app = requireContext().applicationContext
        busy = true; status = label; isCancelable = false
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
        render()
        ProgressKeeper.submitProgress(PROGRESS_KEY, 0, R.string.prism_transfer_working)
        Thread {
            var lastCheck = -1000L
            val idle: () -> Unit = {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastCheck >= 400L) {
                    if (needsIdle) WorldArchives.requireGameStopped(app)
                    if (ProgressKeeper.snapshot().any { it.key != PROGRESS_KEY }) throw IOException("Another task is running")
                    lastCheck = now
                }
            }
            val result = runCatching { idle(); action(idle) }
            Handler(Looper.getMainLooper()).post {
                working.set(false)
                ProgressKeeper.submitProgress(PROGRESS_KEY, -1, -1)
                if (result.getOrNull() is PortableTransfer.Imported) VersionsManager.refresh(TAG)
                if (isAdded && dialog?.isShowing == true) {
                    busy = false; isCancelable = true; status = null
                    (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                    result.onSuccess { status = done(it) }.onFailure { failure(it.message.orEmpty()) }
                    render()
                }
            }
        }.apply { name = "Prism instance snapshot"; start() }
    }
}
