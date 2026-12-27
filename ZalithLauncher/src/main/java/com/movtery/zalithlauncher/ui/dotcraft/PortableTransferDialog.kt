package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.content.Context
import android.text.format.DateFormat
import java.util.Date
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import com.movtery.zalithlauncher.feature.transfer.PortableSettings
import com.movtery.zalithlauncher.feature.transfer.PortableTransfer
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.feature.world.WorldArchives
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit export/import using Android's storage provider picker (Drive, local files, etc.). */
class PortableTransferDialog : DialogFragment() {
    companion object {
        const val TAG = "PrismPortableTransfer"
        private const val PROGRESS = "prism-portable-transfer"
        private val inProgress = AtomicBoolean()

        fun show(owner: Fragment, version: Version?) {
            val fm = owner.parentFragmentManager
            if (fm.findFragmentByTag(TAG) != null) return
            PortableTransferDialog().apply {
                arguments = Bundle().apply {
                    putString("instanceName", version?.getVersionName())
                    putString("instanceRoot", version?.getVersionsFolder())
                }
            }.show(fm, TAG)
        }
    }

    private lateinit var ui: DesktopUi
    private lateinit var body: LinearLayout
    private var worlds = true
    private var configs = false
    private var control = true
    private var busy = false
    private var status: String? = null
    private fun tr(en: String, ru: String) = ui.tr(en, ru)
    private fun provider(uri: Uri): String = if (uri.authority in setOf("com.google.android.apps.docs.storage", "com.google.android.apps.docs.files")) "drive" else "provider"
    private fun mark(context: Context, key: String, uri: Uri) {
        // Metadata only; do not retain URI paths, cloud credentials, or persistent access permissions.
        context.getSharedPreferences("prism_transfer_history", Context.MODE_PRIVATE).edit()
            .putLong("$key-time", System.currentTimeMillis()).putString("$key-provider", provider(uri)).apply()
    }
    private fun selected(): Version? = runCatching { VersionsManager.getVersions().firstOrNull {
        it.isValid() && it.getVersionName() == arguments?.getString("instanceName") &&
            it.getVersionsFolder() == arguments?.getString("instanceRoot") &&
            File(it.getVersionsFolder()).canonicalFile == File(ProfilePathHome.getVersionsHome()).canonicalFile
    } }.getOrNull()

    private val exportInstance = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val version = selected()
            if (version == null) { failure(tr("The selected instance changed.", "Выбранная сборка изменилась.")); return@registerForActivityResult }
            val isolated = version.isIsolation()
            val app = requireContext().applicationContext
            val includeControl = control
            val source = PortableTransfer.Source(version.getVersionName(), version.getVersionPath(),
                if (isolated) version.getGameDir() else version.getVersionPath(), isolated && worlds,
                isolated && configs, version.getVersionConfig().getGraphicsProfile())
            export(uri, "export-instance", tr("Exporting instance…", "Экспорт сборки…"), { output, idle ->
                val data = if (includeControl && version.getVersionConfig().getControl().isNotBlank()) {
                    val dir = File(PathManager.DIR_CTRLMAP_PATH)
                    val file = File(version.getControl())
                    PrismControlLayouts.normalize(app, PrismControlLayouts.exportBytes(dir, file))
                } else null
                PortableTransfer.export(source.copy(controlLayout = data), output, idle)
            }) { count -> tr("Exported instance files: $count", "Файлов сборки экспортировано: $count") }
        }
    }
    private val importInstance = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val app = requireContext().applicationContext
            val target = File(ProfilePathHome.getVersionsHome())
            PrismAlertDialog.Builder(requireContext())
                .setTitle(tr("Import a trusted instance?", "Импортировать доверенную сборку?"))
                .setMessage(tr("Mods and game JARs can run code. Only import archives you trust. A new isolated instance is created; if its name already exists, a suffix is added without replacing anything. Large archives may require extra storage.",
                    "Моды и JAR игры могут выполнять код. Импортируйте только доверенные архивы. Создаётся новая изолированная сборка; если имя занято, добавится суффикс, ничего не перезаписывается. Большой архив потребует свободного места."))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(tr("Import", "Импортировать")) { _, _ ->
                    work(tr("Importing instance…", "Импорт сборки…"), { idle ->
                        (app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open archive")).use {
                            PortableTransfer.importCopy(target, it, idle, PortableTransfer.NameMode.AVAILABLE) { name, bytes ->
                                PrismControlLayouts.saveNew(File(PathManager.DIR_CTRLMAP_PATH), "$name-control",
                                    PrismControlLayouts.normalize(app, bytes))
                            }
                        }.also { mark(app, "import-instance", uri) }
                    }) { result ->
                        VersionsManager.refresh("PortableTransfer")
                        tr("Imported: ${result.name}. Missing game libraries/assets download on launch.",
                            "Импортирована: ${result.name}. Недостающие игровые библиотеки и ресурсы загрузятся при запуске.")
                    }
                }.show()
        }
    }
    private val exportSettings = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) export(uri, "export-settings", tr("Exporting settings…", "Экспорт настроек…"), { output, _ ->
            PortableSettings.write(output); Unit
        }) { tr("Settings exported.", "Настройки экспортированы.") }
    }
    private val importSettings = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val app = requireContext().applicationContext
            work(tr("Checking settings…", "Проверка настроек…"), {
                (app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open settings")).use(PortableSettings::read)
            }) { values ->
                PrismAlertDialog.Builder(requireContext())
                    .setTitle(tr("Apply ${values.size} portable settings?", "Применить переносимые настройки (${values.size})?"))
                    .setMessage(tr("This replaces the corresponding interface, input and monitoring preferences on this device. Existing worlds, accounts, API keys, Java, memory and renderer settings are not changed.",
                        "Будут заменены соответствующие настройки интерфейса, управления и мониторинга этого устройства. Миры, аккаунты, API-ключи, Java, память и рендереры не изменяются."))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(tr("Apply", "Применить")) { _, _ ->
                        work(tr("Applying settings…", "Применение настроек…"), { idle ->
                            idle(); PortableSettings.apply(values); mark(app, "import-settings", uri); Unit
                        }) { tr("Settings applied. Reopen the launcher to refresh every screen.", "Настройки применены. Откройте лаунчер заново для обновления всех экранов.") }
                    }.show()
                tr("Settings file checked.", "Файл настроек проверен.")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        worlds = savedInstanceState?.getBoolean("worlds") ?: true
        configs = savedInstanceState?.getBoolean("configs") ?: false
        control = savedInstanceState?.getBoolean("control") ?: true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("worlds", worlds)
        outState.putBoolean("configs", configs)
        outState.putBoolean("control", control)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        ui = DesktopUi(requireContext())
        body = ui.col().apply { setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(8)) }
        val scroll = ScrollView(requireContext()).apply {
            isFillViewport = false
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        val available = resources.displayMetrics.heightPixels - ui.dp(118)
        val holder = ui.col().apply {
            addView(scroll, LinearLayout.LayoutParams(-1, available.coerceIn(ui.dp(140), ui.dp(420))))
        }
        render()
        return PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Transfer between devices", "Перенос между устройствами"))
            .setView(holder)
            .setNegativeButton(tr("Close", "Закрыть"), null)
            .create().also { dlg -> dlg.setOnShowListener {
                PrismAlertDialog.apply(dlg)
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener { if (!busy) dismiss() }
            } }
    }

    private fun render() {
        body.removeAllViews()
        if (busy) {
            body.addView(ProgressBar(requireContext()).apply { isIndeterminate = true },
                LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { gravity = Gravity.CENTER; topMargin = ui.dp(20) })
            body.addView(ui.emptyState(status.orEmpty()))
            return
        }
        status?.let { body.addView(ui.text(it, 13, DesktopUi.GREEN).apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) }) }
        ui.line(body, tr("Open the Android file picker and choose Google Drive in its navigation menu (if available), another cloud provider or local storage. Export on one device, wait for the provider to upload, then import on the other. This is manual synchronization, without background uploads or sign-in inside Prism Mobile.",
            "Откройте системный проводник и выберите Google Диск в боковом меню (если доступен), другое облако или локальное хранилище. Экспортируйте файл на одном устройстве, дождитесь загрузки в облако, затем импортируйте на другом. Это ручная синхронизация, без фоновых загрузок и авторизации в Prism Mobile."))
        val instance = ui.group(body, tr("Instances", "Сборки"))
        val v = selected()
        ui.line(instance, v?.getVersionName() ?: tr("Select an instance in the main window to export it.", "Для экспорта выберите сборку в главном окне."))
        ui.line(instance, tr("Includes version metadata, game JAR if present, mods, packs, icon and selected Minecraft options. Java, account data, app caches, logs and server lists are not copied.",
            "Включает данные версии, JAR игры при наличии, моды, паки, значок и часть настроек Minecraft. Java, аккаунты, кэш, журналы и списки серверов не копируются."))
        val isolated = v?.isIsolation() == true
        if (v != null && !isolated) ui.line(instance, tr("Shared game folder is not included. Only files within the selected instance folder are exported.",
            "Общая папка игры не включается. Экспортируются только файлы из папки выбранной сборки."))
        fun checkbox(label: String, enabled: Boolean, checked: Boolean, change: (Boolean) -> Unit) =
            CheckBox(requireContext()).apply {
                text = label; setTextColor(DesktopUi.TEXT); textSize = 13f
                buttonDrawable = requireContext().getDrawable(R.drawable.dc_qt_check); buttonTintList = null
                minimumHeight = ui.dp(38); isEnabled = enabled; isChecked = checked && enabled
                setOnCheckedChangeListener { _, value -> change(value) }
            }
        instance.addView(checkbox(tr("Include worlds", "Включить миры"), isolated, worlds) { worlds = it })
        instance.addView(checkbox(tr("Include custom mod configs and scripts", "Включить конфиги модов и скрипты"), isolated, configs) { configs = it })
        instance.addView(checkbox(tr("Include assigned touch layout", "Включить назначенную раскладку управления"),
            v?.getVersionConfig()?.getControl()?.isNotBlank() == true, control) { control = it })
        ui.line(instance, tr("Worlds and third-party mods/configs may contain personal data. Only save the archive in storage you trust. Known credential files are omitted, but mod files are not audited.",
            "Миры, моды и их конфиги могут содержать личные данные. Сохраняйте архив только в доверенном хранилище. Известные файлы учётных данных пропускаются, но содержимое модов не проверяется."))
        ui.addButton(instance, tr("Export instance to file…", "Экспортировать сборку…"), true) {
            v?.let { exportInstance.launch("${it.getVersionName()}-prism-transfer.zip") }
        }.isEnabled = v != null
        ui.addButton(instance, tr("Import instance from file…", "Импортировать сборку из файла…")) {
            importInstance.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        ui.line(instance, tr("If the name exists, import creates a separately named copy. Other instances are never overwritten.",
            "Если имя уже существует, импорт создаст отдельно именованную копию. Другие сборки не перезаписываются."))
        ui.addButton(instance, tr("Transfer individual worlds…", "Перенести отдельные миры…")) {
            v?.let { InstanceUtilitiesDialog.show(this, it.getGameDir()); dismiss() }
        }.isEnabled = v != null
        val settings = ui.group(body, tr("Launcher preferences", "Настройки лаунчера"))
        ui.line(settings, tr("Transfers portable input, appearance and FPS monitoring preferences. No credentials, account names, Java paths, RAM, driver or renderer settings.",
            "Переносит настройки управления, оформления и FPS-мониторинга. Без учётных данных, имён аккаунтов, путей Java, памяти, драйверов и рендереров."))
        ui.addButton(settings, tr("Export settings to file…", "Экспортировать настройки…"), true) {
            exportSettings.launch("Prism-Mobile-settings.json")
        }
        ui.addButton(settings, tr("Import settings from file…", "Импортировать настройки из файла…")) {
            importSettings.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
        val history = ui.group(body, tr("Last successful transfers", "Последние операции переноса"))
        val prefs = requireContext().getSharedPreferences("prism_transfer_history", Context.MODE_PRIVATE)
        listOf("export-instance" to tr("Instance export", "Экспорт сборки"),
            "import-instance" to tr("Instance import", "Импорт сборки"),
            "export-settings" to tr("Settings export", "Экспорт настроек"),
            "import-settings" to tr("Settings import", "Импорт настроек")).forEach { (key, label) ->
            val timestamp = prefs.getLong("$key-time", 0L)
            if (timestamp == 0L) ui.valueRow(history, label, "—") else {
                val where = if (prefs.getString("$key-provider", "") == "drive") "Google Drive" else tr("Document provider", "Провайдер файлов")
                ui.valueRow(history, label, "${DateFormat.getDateFormat(requireContext()).format(Date(timestamp))} ${DateFormat.getTimeFormat(requireContext()).format(Date(timestamp))} · $where", wide = true, fieldWidth = 210)
            }
        }
        ui.line(history, tr("A completed export means the file was passed to the chosen provider. Check cloud upload status in the provider's app.",
            "Завершённый экспорт означает, что файл передан выбранному провайдеру. Статус загрузки в облако проверяйте в приложении провайдера."))
    }

    private fun failure(message: String) {
        if (!isAdded) return
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Transfer not completed", "Перенос не завершён"))
            .setMessage(tr("Close Minecraft and wait for other tasks. On export failure the chosen file may be incomplete.",
                "Закройте Minecraft и дождитесь завершения других операций. При ошибке экспорта выбранный файл может быть неполным.") + "\n\n" + message.take(400))
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun <T> export(uri: Uri, historyKey: String, label: String, operation: (java.io.OutputStream, () -> Unit) -> T, done: (T) -> String) {
        val app = requireContext().applicationContext
        work(label, { idle ->
            (app.contentResolver.openOutputStream(uri, "w") ?: throw IOException("Cannot open destination")).use { output ->
                operation(output, idle)
            }.also { mark(app, historyKey, uri) }
        }, done)
    }

    private fun <T> work(label: String, action: (() -> Unit) -> T, done: (T) -> String) {
        if (busy || ProgressKeeper.hasOngoingTasks() || !inProgress.compareAndSet(false, true)) {
            failure(tr("Another operation is running.", "Выполняется другая операция.")); return
        }
        val app = requireContext().applicationContext
        busy = true; status = label; isCancelable = false
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = false
        render()
        ProgressKeeper.submitProgress(PROGRESS, 0, R.string.prism_transfer_working)
        Thread {
            var lastCheck = -1000L
            val idle: () -> Unit = {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastCheck >= 400L) { WorldArchives.requireGameStopped(app); lastCheck = now }
            }
            val result = runCatching { idle(); action(idle) }
            Handler(Looper.getMainLooper()).post {
                inProgress.set(false)
                ProgressKeeper.submitProgress(PROGRESS, -1, -1)
                if (isAdded && dialog?.isShowing == true) {
                    busy = false; isCancelable = true; status = null
                    (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = true
                    result.onSuccess { status = done(it) }.onFailure { failure(it.message.orEmpty()) }
                    render()
                } else if (result.getOrNull() is PortableTransfer.Imported) {
                    VersionsManager.refresh("PortableTransfer")
                }
            }
        }.apply { name = "Prism portable transfer"; start() }
    }
}
