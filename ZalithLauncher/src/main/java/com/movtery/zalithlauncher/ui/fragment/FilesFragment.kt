package com.movtery.zalithlauncher.ui.fragment

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AlertDialog
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.event.sticky.FileSelectorEvent
import com.movtery.zalithlauncher.feature.files.PrismFileOperations
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import com.movtery.zalithlauncher.ui.dotcraft.PrismFilesView
import com.movtery.zalithlauncher.utils.StoragePermissionsUtils
import com.movtery.zalithlauncher.utils.file.PasteFile
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.UUID

/** Actual Android file browser/folder picker, keeping the caller's root boundary and result contract. */
class FilesFragment : FragmentWithAnim(), PrismFilesView.Commands {
    companion object {
        const val TAG = "FilesFragment"
        const val BUNDLE_LOCK_PATH = "bundle_lock_path"
        const val BUNDLE_LIST_PATH = "bundle_list_path"
        const val BUNDLE_SHOW_FILE = "show_file"
        const val BUNDLE_SHOW_FOLDER = "show_folder"
        const val BUNDLE_QUICK_ACCESS_PATHS = "quick_access_paths"
        const val BUNDLE_MULTI_SELECT_MODE = "multi_select_mode"
        const val BUNDLE_SELECT_FOLDER_MODE = "select_folder_mode"
        const val BUNDLE_REMOVE_LOCK_PATH = "remove_lock_path"
        const val BUNDLE_TITLE_REMOVE_LOCK_PATH = "title_remove_lock_path"
    }
    private var browser: PrismFilesView? = null
    private lateinit var ui: DesktopUi
    private var root: Path? = null
    private var current: File? = null
    private var items: List<Entry> = emptyList()
    private val selected = linkedSetOf<File>()
    private var multi = false
    private var query = ""
    private var caseSensitive = false
    private var loading = false
    private var mutating = false
    private var error: String? = null
    private var request = 0
    private var picker = false
    private var showFiles = true
    private var showFolders = true
    private var quickPaths = true
    private var allowMulti = true
    private var removeLockPath = true
    private var pendingImport: String? = null
    private var openDocumentLauncher: ActivityResultLauncher<Any?>? = null

    private fun tr(en: String, ru: String) = ui.tr(en, ru)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingImport = savedInstanceState?.getString("file_import_dir")
        openDocumentLauncher = registerForActivityResult(OpenDocumentWithExtension(null, true)) { uris ->
            val destination = pendingImport?.let(::File)
            pendingImport = null
            val lock = root
            if (destination != null && lock != null && !uris.isNullOrEmpty()) {
                val app = requireContext().applicationContext
                work(tr("Importing files…", "Импорт файлов…")) {
                    uris.forEach { uri ->
                        val name = Tools.getFileName(app, uri) ?: throw IOException("Missing file name")
                        val stream = app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open selected file")
                        stream.use { PrismFileOperations.importFile(lock, destination, name, it) }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("file_current_path", current?.absolutePath)
        outState.putString("file_import_dir", pendingImport)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        ui = DesktopUi(requireContext())
        val args = arguments ?: Bundle()
        picker = args.getBoolean(BUNDLE_SELECT_FOLDER_MODE, false)
        showFiles = args.getBoolean(BUNDLE_SHOW_FILE, true)
        showFolders = args.getBoolean(BUNDLE_SHOW_FOLDER, true)
        allowMulti = args.getBoolean(BUNDLE_MULTI_SELECT_MODE, true)
        quickPaths = args.getBoolean(BUNDLE_QUICK_ACCESS_PATHS, true)
        removeLockPath = args.getBoolean(BUNDLE_REMOVE_LOCK_PATH, true)
        // An explicitly requested app-internal folder (e.g. Java runtimes) is itself
        // the lock. Never expose the entire internal data directory as a fallback.
        val approvedInternal = if (!args.containsKey(BUNDLE_LOCK_PATH)) runCatching {
            val requested = args.getString(BUNDLE_LIST_PATH)?.let(::File)?.canonicalFile
            val data = File(requireContext().applicationInfo.dataDir).canonicalFile.toPath()
            requested?.takeIf { it.toPath() != data && it.toPath().startsWith(data) && it.isDirectory }
        }.getOrNull() else null
        root = runCatching { PrismFileOperations.root(
            args.getString(BUNDLE_LOCK_PATH)?.let(::File) ?: approvedInternal ?: Environment.getExternalStorageDirectory()
        ) }.getOrNull()
        val wanted = state?.getString("file_current_path") ?: args.getString(BUNDLE_LIST_PATH)
        current = root?.let { lock ->
            wanted?.let { name -> runCatching { PrismFileOperations.resolve(lock, File(name).canonicalFile, directory = true).toFile() }.getOrNull() }
                ?: lock.toFile()
        }
        return PrismFilesView(requireContext(), picker, allowMulti, this).also { browser = it }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (root == null || current == null) {
            error = tr("The requested folder is unavailable.", "Запрошенная папка недоступна.")
            update()
        } else load(checkPermission = true)
    }

    private fun visibleItems() = if (query.isBlank()) items
    else items.filter { it.file.name.contains(query, ignoreCase = !caseSensitive) }
    private fun safeQuick(file: File?): File? {
        val lock = root ?: return null
        return runCatching { file?.let { PrismFileOperations.resolve(lock, it.canonicalFile, directory = true).toFile() } }.getOrNull()
    }

    private fun update() {
        val v = browser ?: return
        val lock = root
        val directory = current
        if (lock != null && directory != null) {
            val relative = lock.relativize(directory.toPath())
            val base = if (safeQuick(Environment.getExternalStorageDirectory()) == lock.toFile())
                tr("Device storage", "Память устройства") else lock.fileName?.toString()?.takeIf { it.isNotBlank() } ?: "/"
            val parts = mutableListOf(base to lock.toFile())
            var path: Path = lock
            for (p in relative) {
                if (p.toString().isBlank()) continue
                path = path.resolve(p)
                parts.add(p.toString() to path.toFile())
            }
            v.setLocation(parts)
        }
        v.update(visibleItems(), selected, multi, loading || mutating, error,
            lock != null && directory?.toPath() != lock,
            PasteFile.getInstance().pasteType != null,
            quickPaths && safeQuick(Environment.getExternalStorageDirectory()) != null,
            quickPaths && safeQuick(requireContext().getExternalFilesDir(null)) != null, query.isNotBlank())
    }

    private fun load(checkPermission: Boolean = false) {
        if (mutating) return
        val lock = root ?: return
        val directory = current ?: return
        if (checkPermission && directory == safeQuick(Environment.getExternalStorageDirectory())) {
            StoragePermissionsUtils.checkPermissions(requireActivity(), R.string.file_external_storage, permissionGranted = null)
        }
        loading = true; error = null; items = emptyList()
        selected.clear()
        update()
        val generation = ++request
        Thread {
            val result = runCatching { PrismFileOperations.list(lock, directory, showFiles, showFolders) }
            Handler(Looper.getMainLooper()).post {
                if (generation == request && browser != null && isAdded) {
                    loading = false
                    result.onSuccess { listing -> current = listing.folder; items = listing.entries }
                        .onFailure { error = tr("Cannot read this folder. Check storage permission and try Refresh.",
                            "Не удалось открыть папку. Проверьте доступ к хранилищу и нажмите «Обновить».") }
                    update()
                }
            }
        }.apply { name = "Prism file listing"; start() }
    }

    override fun openFolder(folder: File) {
        if (mutating) return
        val lock = root ?: return
        val target = runCatching { PrismFileOperations.resolve(lock, folder, directory = true).toFile() }.getOrNull()
        if (target == null) {
            toast(tr("Folder is unavailable or outside this location.", "Папка недоступна или находится за пределами выбранного каталога."))
            return
        }
        if (folder == current && !loading) return
        current = target; multi = false; selected.clear()
        browser?.closeSearch()
        load(checkPermission = true)
    }

    override fun filter(query: String, caseSensitive: Boolean) {
        this.query = query; this.caseSensitive = caseSensitive
        selected.clear()
        update()
    }

    override fun open(entry: Entry) {
        if (mutating || loading || entry.kind !in listOf(Kind.FILE, Kind.FOLDER)) return
        if (multi) {
            if (!selected.add(entry.file)) selected.remove(entry.file)
            update()
        } else if (entry.kind == Kind.FOLDER) openFolder(entry.file)
        else details(entry)
    }

    override fun details(entry: Entry) {
        if (mutating || loading || entry.kind !in listOf(Kind.FILE, Kind.FOLDER)) return
        if (multi) {
            if (selected.isEmpty()) selected.add(entry.file)
            actionMenu(selected.toList())
        } else actionMenu(listOf(entry.file))
    }

    override fun action(id: String) {
        if (mutating) {
            toast(tr("Wait for the current file operation.", "Дождитесь окончания операции с файлами."))
            return
        }
        val lock = root
        val folder = current
        when (id) {
            "close" -> forceBack()
            "finish" -> {
                if (!picker) forceBack()
                else if (lock != null && folder != null && !loading && error == null) {
                    val chosen = runCatching { if (removeLockPath) PrismFileOperations.relative(lock, folder)
                        else PrismFileOperations.resolve(lock, folder, directory = true).toString() }.getOrNull()
                    if (chosen != null) {
                        EventBus.getDefault().postSticky(FileSelectorEvent(chosen))
                        forceBack()
                    }
                }
            }
            "up" -> if (lock != null && folder != null && folder.toPath() != lock) folder.parentFile?.let(::openFolder)
            "refresh" -> load(checkPermission = true)
            "device" -> safeQuick(Environment.getExternalStorageDirectory())?.let(::openFolder)
            "private" -> safeQuick(requireContext().getExternalFilesDir(null))?.let(::openFolder)
            "search" -> { multi = false; selected.clear(); update()
                if (browser?.searchVisible() == true) browser?.closeSearch() else browser?.showSearch() }
            "multi" -> { multi = !multi; selected.clear(); update() }
            "all" -> {
                val visible = visibleItems().filter { it.kind == Kind.FILE || it.kind == Kind.FOLDER }.map { it.file }
                if (selected.containsAll(visible)) selected.clear() else { selected.clear(); selected.addAll(visible) }
                update()
            }
            "selected" -> if (selected.isNotEmpty()) actionMenu(selected.toList())
            "path" -> if (lock != null && folder != null) prompt(
                tr("Go to folder", "Перейти к папке"), folder.absolutePath, tr("Open", "Открыть")) { text ->
                val candidate = if (text.startsWith("/")) File(text) else File(lock.toFile(), text.removePrefix("./"))
                PrismFileOperations.resolve(lock, candidate, directory = true)
                openFolder(candidate)
            }
            "import" -> if (lock != null && folder != null) {
                pendingImport = folder.absolutePath
                openDocumentLauncher?.launch(null)
            }
            "mkdir" -> if (lock != null && folder != null) prompt(
                tr("Create folder", "Создать папку"), "", tr("Create", "Создать")) { name ->
                // Validate before closing the input; nested folder paths are allowed, traversal is not.
                if (name.split('/').any { !PrismFileOperations.validName(it) }) throw IOException(tr("Invalid folder name", "Недопустимое имя папки"))
                work(tr("Creating folder…", "Создание папки…")) { PrismFileOperations.createFolder(lock, folder, name) }
            }
            "paste" -> if (lock != null && folder != null) paste(lock, folder)
        }
    }

    private fun prompt(title: String, value: String, button: String, perform: (String) -> Unit) {
        val input = ui.edit(title, value)
        val dlg = PrismAlertDialog.Builder(requireContext()).setTitle(title).setView(input)
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(button, null).create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching { perform(input.text.toString()) }
                    .onSuccess { dlg.dismiss() }
                    .onFailure { input.error = it.message ?: tr("Invalid value", "Недопустимое значение") }
            }
        }
        dlg.show()
    }

    private fun actionMenu(files: List<File>) {
        val lock = root ?: return
        val folder = current ?: return
        val valid = runCatching { files.distinct().filter { candidate ->
            PrismFileOperations.resolve(lock, candidate).parent == folder.toPath()
        } }.getOrNull().orEmpty()
        if (valid.isEmpty() || valid.size != files.distinct().size) return
        val content = ui.col().apply { setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(5)) }
        val info = if (valid.size == 1) valid[0].name else tr("Selected items: ${valid.size}", "Выбрано элементов: ${valid.size}")
        content.addView(ui.text(info, 14, DesktopUi.TEXT, true).apply { maxLines = 2; setPadding(ui.dp(8),0,ui.dp(8),ui.dp(6)) })
        val dialog = PrismAlertDialog.Builder(requireContext()).setTitle(tr("File actions", "Действия с файлами"))
            .setView(content).setNegativeButton(android.R.string.cancel, null).create()
        fun add(label: String, image: Int, dangerous: Boolean = false, callback: () -> Unit) {
            val row = ui.row().apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(9), 0, ui.dp(9), 0)
                background = ui.clickBox(DesktopUi.PANEL, DesktopUi.EDGE)
                contentDescription = label; isFocusable = true; setOnClickListener { dialog.dismiss(); callback() }
            }
            row.addView(ImageView(requireContext()).apply { setImageResource(image) }, LinearLayout.LayoutParams(ui.dp(21),ui.dp(21)).apply{marginEnd=ui.dp(10)})
            row.addView(ui.text(label,14,if(dangerous) android.graphics.Color.rgb(230,136,125) else DesktopUi.TEXT), LinearLayout.LayoutParams(-1,-1))
            content.addView(row,LinearLayout.LayoutParams(-1,ui.dp(40)).apply{bottomMargin=ui.dp(4)})
        }
        fun clipboard(move: Boolean) {
            PasteFile.getInstance().setPaste(folder, valid, if(move) PasteFile.PasteType.MOVE else PasteFile.PasteType.COPY)
            multi = false; selected.clear(); update()
            toast(tr("Items selected. Open destination and tap Paste.", "Элементы выбраны. Откройте нужную папку и нажмите «Вставить»."))
        }
        add(tr("Copy", "Копировать"), R.drawable.dc_prism_copy) { clipboard(false) }
        add(tr("Move", "Переместить"), R.drawable.dc_prism_export) { clipboard(true) }
        if (valid.size == 1) {
            val file = valid.single()
            add(tr("Rename", "Переименовать"), R.drawable.dc_prism_rename) {
                prompt(tr("Rename", "Переименовать"), file.name, tr("Save", "Сохранить")) { name ->
                    if (!PrismFileOperations.validName(name)) throw IOException(tr("Invalid name", "Недопустимое имя"))
                    work(tr("Renaming…", "Переименование…")) { PrismFileOperations.rename(lock, file, name) }
                }
            }
            if (file.isFile) add(tr("Share file", "Поделиться файлом"), R.drawable.dc_prism_export) { share(lock, file) }
        }
        add(tr("Delete", "Удалить"), R.drawable.dc_prism_delete, true) {
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Delete selected items?", "Удалить выбранные элементы?"))
                .setMessage(info + "\n" + tr("This permanently removes the selected files or folders.", "Файлы и папки будут удалены безвозвратно."))
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(tr("Delete", "Удалить")) { _, _ ->
                    work(tr("Deleting…", "Удаление…")) { PrismFileOperations.delete(lock, valid) }
                }.show()
        }
        dialog.show()
    }

    private fun share(lock: Path, file: File) {
        runCatching {
            val path = PrismFileOperations.resolve(lock, file)
            if (!path.toFile().isFile) throw IOException("Not a regular file")
            val uri = DocumentsContract.buildDocumentUri(getString(R.string.storageProviderAuthorities), path.toString())
            // The chosen file only, with a read-only URI grant.
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, file.name))
        }.onFailure { toast(tr("Cannot share this file.", "Не удалось поделиться файлом.")) }
    }

    private fun paste(lock: Path, folder: File) {
        val clipboard = PasteFile.getInstance()
        val origin = clipboard.pasteRoot ?: return
        val entries = clipboard.copyFilesSnapshot
        val move = clipboard.pasteType == PasteFile.PasteType.MOVE
        if (entries.isEmpty()) return
        val perform = {
            work(if(move) tr("Moving files…", "Перемещение файлов…") else tr("Copying files…", "Копирование файлов…")) {
                PrismFileOperations.paste(lock, folder, origin, entries, move)
                clipboard.clearPaste()
            }
        }
        if (move) PrismAlertDialog.Builder(requireContext())
            .setTitle(tr("Move selected items?", "Переместить выбранные элементы?"))
            .setMessage(tr("Move ${entries.size} item(s) to this folder? Existing files will not be overwritten.",
                "Переместить элементов: ${entries.size}? Существующие файлы не будут заменены."))
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(tr("Move", "Переместить")) { _, _ -> perform() }.show()
        else perform()
    }

    private fun work(message: String, operation: () -> Unit) {
        if (mutating) return
        mutating = true; multi = false; selected.clear(); request++
        error = null; update()
        val record = "prism-files-" + UUID.randomUUID()
        ProgressKeeper.submitProgress(record, 0, R.string.prism_file_utility_working)
        Thread {
            val result = runCatching(operation)
            Handler(Looper.getMainLooper()).post {
                ProgressKeeper.submitProgress(record, -1, -1)
                mutating = false
                if (browser != null && isAdded) {
                    result.onSuccess { toast(tr("File operation completed", "Операция завершена")) }
                        .onFailure {
                            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Operation not completed", "Операция не завершена"))
                                .setMessage(tr("Check available storage, permissions and the chosen paths.", "Проверьте свободное место, разрешения и выбранные папки.") + "\n" + (it.message ?: ""))
                                .setPositiveButton(android.R.string.ok, null).show()
                        }
                    load()
                }
            }
        }.apply { name = "Prism file operation"; start() }
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    override fun onBackPressed(): Boolean {
        if (mutating) { toast(tr("Wait for the current file operation.", "Дождитесь окончания операции с файлами.")); return false }
        if (browser?.searchVisible() == true) { browser?.closeSearch(); return false }
        if (multi) { multi = false; selected.clear(); update(); return false }
        val directory = current
        if (root != null && directory != null && directory.toPath() != root) {
            directory.parentFile?.let(::openFolder)
            return false
        }
        return true
    }

    override fun onDestroyView() { request++; browser = null; super.onDestroyView() }
    override fun slideIn(animPlayer: AnimPlayer) = Unit
    override fun slideOut(animPlayer: AnimPlayer) = Unit
}
