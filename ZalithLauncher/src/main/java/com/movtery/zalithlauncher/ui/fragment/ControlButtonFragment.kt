package com.movtery.zalithlauncher.ui.fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.event.sticky.FileSelectorEvent
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.task.Task
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dialog.ControlInfoDialog
import com.movtery.zalithlauncher.ui.dialog.EditControlInfoDialog
import com.movtery.zalithlauncher.ui.dialog.FilesDialog
import com.movtery.zalithlauncher.ui.dialog.FilesDialog.FilesButton
import com.movtery.zalithlauncher.ui.dialog.TipDialog
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.PrismControlLayouts
import net.kdt.pojavlaunch.fragments.GamepadMapperFragment
import com.movtery.zalithlauncher.ui.subassembly.customcontrols.ControlInfoData
import com.movtery.zalithlauncher.ui.subassembly.customcontrols.ControlSelectedListener
import com.movtery.zalithlauncher.ui.subassembly.customcontrols.ControlsListViewCreator
import com.movtery.zalithlauncher.ui.subassembly.customcontrols.EditControlData.Companion.createNewControlFile
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.file.PasteFile
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.CustomControlsActivity
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension
import org.greenrobot.eventbus.EventBus
import java.io.File

/** Native Prism manager for the existing Zalith JSON layout engine. */
class ControlButtonFragment : FragmentWithAnim() {
    companion object {
        const val TAG = "ControlButtonFragment"
        const val BUNDLE_SELECT_CONTROL = "bundle_select_control"
    }

    private var window: PrismWindow? = null
    private lateinit var creator: ControlsListViewCreator
    private lateinit var empty: TextView
    private lateinit var count: TextView
    private lateinit var selectionStatus:TextView
    private var selectedName: String? = null
    private var selectMode = false
    private var query = ""
    private var pendingExport: String? = null
    private fun tr(en: String, ru: String) = DesktopUi(requireContext()).tr(en,ru)

    private val openDocumentLauncher = registerForActivityResult(OpenDocumentWithExtension("json", true)) { uris: List<Uri>? ->
        if (uris.isNullOrEmpty() || !isAdded) return@registerForActivityResult
        val ctx = requireContext().applicationContext
        val resolver = ctx.contentResolver
        val dir = File(PathManager.DIR_CTRLMAP_PATH)
        val dialog = ZHTools.showTaskRunningDialog(requireContext())
        Task.runTask {
            val imported = mutableListOf<File>()
            val rejected = mutableListOf<String>()
            uris.filterNotNull().take(32).forEach { uri ->
                val name = runCatching { resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } }.getOrNull() ?: "imported-layout.json"
                runCatching {
                    resolver.openInputStream(uri)?.use { PrismControlLayouts.importFile(ctx,dir,name,it) }
                        ?: error("Cannot read selected document")
                }.onSuccess { imported += it }.onFailure { rejected += name.take(120) }
            }
            Pair(imported,rejected)
        }.ended(TaskExecutors.getAndroidUI()) { result ->
            if (result != null && isAdded && window != null) {
                result.first.lastOrNull()?.let { selectedName=it.name }
                creator.refresh()
                val summary=tr("Imported: "+result.first.size,"Импортировано: "+result.first.size)
                if(result.second.isEmpty())Toast.makeText(requireContext(),summary,Toast.LENGTH_SHORT).show()
                else PrismAlertDialog.Builder(requireContext()).setTitle(tr("Import result","Результат импорта"))
                    .setMessage(summary+"\n"+tr("Rejected invalid/unsupported layouts:","Отклонены повреждённые или неподдерживаемые раскладки:")+"\n"+result.second.joinToString("\n"))
                    .setPositiveButton(android.R.string.ok,null).show()
            }
        }.onThrowable { Tools.showErrorRemote(it) }.finallyTask(TaskExecutors.getAndroidUI()) {
            dialog.dismiss()
        }.execute()
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val name = pendingExport
        pendingExport = null
        if (uri == null || name == null || !isAdded) return@registerForActivityResult
        val ctx=requireContext().applicationContext
        val dir=File(PathManager.DIR_CTRLMAP_PATH)
        Task.runTask {
            val bytes=PrismControlLayouts.exportBytes(dir,File(dir,name))
            ctx.contentResolver.openOutputStream(uri,"w")?.use{it.write(bytes)} ?: error("Cannot open destination")
        }.ended(TaskExecutors.getAndroidUI()) {
            if(isAdded)Toast.makeText(requireContext(),tr("Layout exported","Раскладка экспортирована"),Toast.LENGTH_SHORT).show()
        }.onThrowable { Tools.showErrorRemote(it) }.execute()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        selectMode = arguments?.getBoolean(BUNDLE_SELECT_CONTROL) ?: false
        selectedName = state?.getString("selected_layout")
        query = state?.getString("layout_search").orEmpty()
        pendingExport=state?.getString("pending_layout_export")
        val root = PrismWindow(requireContext(), getString(R.string.prism_controls_title) + " — Prism Mobile",
            showNav = DesktopUi(requireContext()).modern, showActions = true) { forceBack() }
        window = root
        val ui = root.ui
        root.actionsRatio = .19f
        root.heading(getString(if (selectMode) R.string.prism_controls_pick else R.string.prism_controls_title), R.drawable.dc_prism_instance_settings)
        if(ui.modern){
            root.nav(tr("My layouts","Мои раскладки"),R.drawable.dc_prism_instance_settings,true){if(::creator.isInitialized)creator.refresh()}
            root.nav(tr("Presets","Готовые раскладки"),R.drawable.dc_prism_new,false){showPresets()}
            if(!selectMode)root.nav(tr("Gamepad","Геймпад"),R.drawable.dc_prism_settings,false){
                ZHTools.swapFragmentWithAnim(this,GamepadMapperFragment::class.java,GamepadMapperFragment.TAG,null)
            }
        }
        val header = ui.col().apply {
            if(ui.modern){setPadding(ui.dp(10),ui.dp(8),ui.dp(10),ui.dp(8));background=ui.modernBox(DesktopUi.MODERN_SURFACE,14)}
            addView(ui.text(getString(R.string.prism_controls_subtitle), 12, DesktopUi.MUTED),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(8) })
        }
        val search = ui.edit(getString(R.string.prism_controls_search), query).apply {
            contentDescription = getString(R.string.prism_controls_search)
        }
        val searchRow=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        searchRow.addView(search,LinearLayout.LayoutParams(0,ui.dp(if(ui.modern)48 else 39),1f))
        val clear=ui.button("×"){search.setText("")}.apply{
            contentDescription=tr("Clear layout search","Очистить поиск раскладок");tooltipText=contentDescription
        }
        searchRow.addView(clear,LinearLayout.LayoutParams(ui.dp(if(ui.modern)48 else 42),ui.dp(if(ui.modern)48 else 39)).apply{marginStart=ui.dp(4)})
        header.addView(searchRow, LinearLayout.LayoutParams(-1,-2))
        selectionStatus=ui.text("",12,DesktopUi.MUTED).apply{
            setPadding(ui.dp(5),ui.dp(5),ui.dp(5),0);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.MIDDLE
        }
        header.addView(selectionStatus,LinearLayout.LayoutParams(-1,-2))
        root.installHeader(header)

        val content = ui.col()
        val columnHeading = ui.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(10), 0, ui.dp(8), 0)
            background = if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,12) else ui.box(DesktopUi.HEADER, DesktopUi.EDGE)
        }
        columnHeading.addView(ui.text(getString(R.string.controls_info_name), 12, DesktopUi.TEXT, true), LinearLayout.LayoutParams(0, -1, 1f))
        count = ui.text("", 12, DesktopUi.MUTED)
        columnHeading.addView(count, LinearLayout.LayoutParams(-2, -1))
        content.addView(columnHeading, LinearLayout.LayoutParams(-1, ui.dp(if(ui.modern)43 else 32)))
        val list = RecyclerView(requireContext()).apply {
            id = R.id.recycler_view
            setBackgroundColor(if(ui.modern)DesktopUi.MODERN_BG else DesktopUi.TABLE)
            if(ui.modern)setPadding(ui.dp(3),ui.dp(3),ui.dp(3),ui.dp(6))
            isVerticalScrollBarEnabled = true
            clipToPadding = false
            itemAnimator = null
        }
        val listFrame = FrameLayout(requireContext())
        listFrame.addView(list, FrameLayout.LayoutParams(-1, -1))
        empty = ui.emptyState(getString(R.string.prism_controls_loading))
        listFrame.addView(empty, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        content.addView(listFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        root.useView(content)
        creator = ControlsListViewCreator(requireContext(), list).apply {
            setManagerMode(true)
            setSelectedListener(object : ControlSelectedListener() {
                override fun onItemSelected(file: File) {
                    if (selectMode) choose(file)
                    else {
                        selectedName = file.name
                        setSelection(selectedName)
                        renderActions()
                    }
                }
                override fun onItemLongClick(file: File) {
                    if (selectMode) return
                    selectedName = file.name
                    setSelection(selectedName)
                    renderActions()
                    askDefault(file)
                }
            })
            setRefreshListener {
                if (window !== root) return@setRefreshListener
                val item = getItem(selectedName)
                if (item == null || item.isInvalid) {
                    // A filter must not silently select a different layout for destructive/edit actions.
                    val default = File(AllSettings.defaultCtrl.getValue()).name
                    selectedName = if(query.isNotBlank())null else default.takeIf { getItem(it)?.isInvalid == false } ?: firstValidName()
                }
                setSelection(selectedName)
                empty.visibility = if (itemCount == 0) View.VISIBLE else View.GONE
                empty.text = getString(if (query.isBlank()) R.string.prism_controls_empty else R.string.prism_controls_search_empty)
                count.text = getString(R.string.prism_controls_count, itemCount)
                renderActions()
            }
            setShowSearchResultsOnly(true)
        }
        search.doAfterTextChanged {
            query = it?.toString().orEmpty()
            // The async scan may complete later; prevent actions against a stale hidden selection.
            selectedName=null
            creator.setSelection(null)
            renderActions()
            creator.searchControls(null, query, false)
        }
        root.bottom({
            PrismAlertDialog.Builder(requireContext()).setTitle(R.string.prism_controls_title)
                .setMessage(R.string.prism_controls_help).setPositiveButton(android.R.string.ok, null).show()
        }, listOf(getString(R.string.generic_close) to { forceBack() }))
        renderActions()
        creator.listAtPath()
        if (query.isNotBlank()) creator.searchControls(null, query, false)
        return root
    }

    private fun selected(): File? {
        val name = selectedName ?: return null
        val entry = creator.getItem(name) ?: return null
        if (entry.isInvalid) return null
        return File(creator.fullPath, name).takeIf { it.isFile }
    }

    private fun renderActions() {
        val root = window ?: return
        root.actions.removeAllViews()
        val ui = root.ui
        val file = if(::creator.isInitialized)selected() else null
        if(::selectionStatus.isInitialized){
            selectionStatus.text=if(file==null)tr("No layout selected","Раскладка не выбрана")
            else tr("Selected: ","Выбрана: ")+file.name+
                if(file.absolutePath==AllSettings.defaultCtrl.getValue())tr(" · Default"," · Основная")else ""
            selectionStatus.setTextColor(if(file!=null)DesktopUi.BLUE else DesktopUi.MUTED)
        }
        root.actions.addView(ui.text(if (selectMode) getString(R.string.prism_controls_pick) else getString(R.string.prism_controls_title), 12, DesktopUi.MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(ui.dp(3), ui.dp(8), ui.dp(3), ui.dp(6))
        })
        if(!ui.modern){
            root.action(tr("Presets","Готовые раскладки")) { showPresets() }
            if(!selectMode) root.action(tr("Gamepad","Геймпад")) { ZHTools.swapFragmentWithAnim(this,GamepadMapperFragment::class.java,GamepadMapperFragment.TAG,null) }
        }
        root.action(getString(R.string.prism_controls_import)) {
            openDocumentLauncher.launch(".json")
        }
        root.action(getString(R.string.prism_controls_new)) { createLayout() }
        root.action(getString(R.string.generic_refresh)) { creator.refresh() }
        ui.rule(root.actions)
        if (selectMode) {
            root.action(getString(R.string.generic_confirm), file != null) { file?.let(::choose) }
        } else {
            root.action(getString(R.string.prism_controls_edit), file != null) { file?.let(::openEditor) }
            root.action(getString(R.string.prism_controls_info), file != null) { file?.let(::showInfo) }
            root.action(tr("Export JSON","Экспорт JSON"),file != null) { file?.let { pendingExport=it.name;exportLauncher.launch(it.name) } }
            root.action(getString(R.string.prism_controls_set_default), file != null && file.absolutePath != AllSettings.defaultCtrl.getValue()) {
                file?.let(::askDefault)
            }
            root.action(getString(R.string.prism_controls_more), file != null) { file?.let(::showFileActions) }
        }
        if (PasteFile.getInstance().pasteType != null) {
            root.action(getString(R.string.generic_paste)) {
                PasteFile.getInstance().pasteFiles(requireActivity(), File(PathManager.DIR_CTRLMAP_PATH), null,
                    Task.runTask(TaskExecutors.getAndroidUI()) { creator.refresh() })
            }
        }
    }

    private fun showPresets() {
        val choices=PrismControlLayouts.Preset.entries
        val ctx=requireContext()
        val ui=DesktopUi(ctx)
        if(ui.modern){
            val list=ui.col().apply{setPadding(ui.dp(12),ui.dp(4),ui.dp(12),ui.dp(6))}
            val scroll=ui.scrolling(list)
            val holder=ui.col();holder.addView(scroll,LinearLayout.LayoutParams(-1,
                minOf(ui.dp(470),(resources.displayMetrics.heightPixels-ui.dp(120)).coerceAtLeast(ui.dp(150)))))
            val dialog=PrismAlertDialog.Builder(ctx).setTitle(tr("Create and use a preset","Создать и применить раскладку"))
                .setView(holder).setNegativeButton(android.R.string.cancel,null).create()
            for(preset in choices){
                val row=ui.row().apply{
                    gravity=Gravity.CENTER_VERTICAL;minimumHeight=ui.dp(72);setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10))
                    background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20FFFFFF),
                        ui.modernBox(DesktopUi.MODERN_ELEVATED,12),null)
                }
                row.addView(android.widget.ImageView(ctx).apply{
                    setImageResource(if(preset==PrismControlLayouts.Preset.GAMEPAD)R.drawable.dc_prism_settings else R.drawable.dc_prism_instance_settings)
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },LinearLayout.LayoutParams(ui.dp(36),ui.dp(36)).apply{marginEnd=ui.dp(12)})
                val labels=ui.col();val name=PrismControlLayouts.name(ctx,preset)
                labels.addView(ui.text(name,15,DesktopUi.TEXT,true))
                labels.addView(ui.text(PrismControlLayouts.description(ctx,preset),12,DesktopUi.MUTED).apply{setPadding(0,ui.dp(4),0,0)})
                row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
                row.contentDescription=name;row.isFocusable=true;row.setOnClickListener{dialog.dismiss();installPreset(preset)}
                list.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(6)})
            }
            dialog.show();return
        }
        val labels=choices.map{PrismControlLayouts.name(ctx,it)+"\n"+PrismControlLayouts.description(ctx,it)}.toTypedArray()
        PrismAlertDialog.Builder(ctx).setTitle(tr("Create and use a preset","Создать и применить раскладку"))
            .setItems(labels){_,index->installPreset(choices[index])}
            .setNegativeButton(android.R.string.cancel,null).show()
    }

    private fun installPreset(preset:PrismControlLayouts.Preset) {
        val ctx=requireContext().applicationContext
        val dir=File(PathManager.DIR_CTRLMAP_PATH)
        val dialog=ZHTools.showTaskRunningDialog(requireContext())
        Task.runTask { PrismControlLayouts.createPreset(ctx,dir,preset) }
            .ended(TaskExecutors.getAndroidUI()) { file ->
                if(file!=null && isAdded && window!=null){
                    selectedName=file.name
                    if(selectMode)choose(file)
                    else {
                        AllSettings.defaultCtrl.put(file.absolutePath).save()
                        creator.refresh()
                        Toast.makeText(requireContext(),tr("Preset applied. You can edit the copy.","Раскладка применена. Копию можно редактировать."),Toast.LENGTH_SHORT).show()
                    }
                }
            }.onThrowable { Tools.showErrorRemote(it) }.finallyTask(TaskExecutors.getAndroidUI()){dialog.dismiss()}.execute()
    }

    private fun choose(file: File) {
        EventBus.getDefault().postSticky(FileSelectorEvent(file.absolutePath.replace(PathManager.DIR_CTRLMAP_PATH, ".")))
        Tools.removeCurrentFragment(requireActivity())
    }

    private fun askDefault(file: File) {
        TipDialog.Builder(requireContext()).setTitle(R.string.pedit_control)
            .setMessage(R.string.controls_set_default_message)
            .setConfirmClickListener {
                if (file.isFile) {
                    AllSettings.defaultCtrl.put(file.absolutePath).save()
                    creator.setSelection(selectedName)
                    renderActions()
                }
            }.showDialog()
    }

    private fun createLayout() {
        val dialog = EditControlInfoDialog(requireContext(), true, null, ControlInfoData())
        dialog.setTitle(getString(R.string.controls_create_new))
        dialog.setOnConfirmClickListener { input, info ->
            val base = input.trim().removeSuffix(".json")
            if (base.isBlank() || base == "." || base == ".." || base.any { it == '/' || it == '\\' || it.code == 0 }) {
                dialog.fileNameEditBox.error = getString(R.string.prism_controls_filename_invalid)
                return@setOnConfirmClickListener
            }
            val file = File(creator.fullPath, "$base.json")
            if (file.exists()) {
                dialog.fileNameEditBox.error = getString(R.string.file_rename_exitis)
                return@setOnConfirmClickListener
            }
            createNewControlFile(requireContext(), file, info)
            if (file.isFile) {
                selectedName = file.name
                creator.refresh()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showInfo(file: File) {
        val info = creator.getItem(file.name)?.controlInfoData ?: return
        ControlInfoDialog(requireContext(), info, Task.runTask(TaskExecutors.getAndroidUI()) { creator.refresh() }).show()
    }

    private fun openEditor(file: File) {
        if (isTaskRunning()) {
            Toast.makeText(requireContext(), R.string.tasks_ongoing, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(requireContext(), CustomControlsActivity::class.java).putExtra(CustomControlsActivity.BUNDLE_CONTROL_PATH, file.absolutePath))
    }

    private fun showFileActions(file: File) {
        val buttons = FilesButton().apply {
            setButtonVisibility(true, true, true, true, true, false)
            setTitleText(file.name)
        }
        FilesDialog(requireContext(), buttons, Task.runTask(TaskExecutors.getAndroidUI()) { creator.refresh() }, creator.fullPath, file).apply {
            setFileSuffix(".json")
            setCopyButtonClick { renderActions() }
            show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (window != null && ::creator.isInitialized) creator.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_layout", selectedName)
        outState.putString("layout_search", query)
        outState.putString("pending_layout_export",pendingExport)
        super.onSaveInstanceState(outState)
    }
    override fun onDestroyView() { window = null; super.onDestroyView() }
    override fun slideIn(animPlayer: AnimPlayer) {}
    override fun slideOut(animPlayer: AnimPlayer) {}
}
