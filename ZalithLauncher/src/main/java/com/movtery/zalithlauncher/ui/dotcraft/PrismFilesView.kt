package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Entry
import com.movtery.zalithlauncher.feature.files.PrismFileOperations.Kind
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Compact Prism file browser. A recycled real list, not a desktop-sized mock or screenshot. */
class PrismFilesView(context: Context, private val folderPicker: Boolean,
                     private val allowMulti: Boolean, private val commands: Commands) : LinearLayout(context) {
    interface Commands {
        fun action(id: String)
        fun open(entry: Entry)
        fun details(entry: Entry)
        fun openFolder(folder: File)
        fun filter(query: String, caseSensitive: Boolean)
    }

    private val ui = DesktopUi(context)
    private val modern get()=ui.modern
    private var navRail:LinearLayout?=null
    private var navScroll:ScrollView?=null
    private fun modernSurface(fill:Int,stroke:Int=fill,radius:Int=12)=android.graphics.drawable.GradientDrawable().apply{
        setColor(fill);cornerRadius=ui.dp(radius).toFloat();setStroke(ui.dp(1),stroke)
    }
    private fun modernClick(fill:Int,stroke:Int=fill)=android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x20FFFFFF),modernSurface(fill,stroke),null)

    private fun tr(en: String, ru: String) = ui.tr(en, ru)
    private val toolbar = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
    private val toolScroll = horizontal(toolbar)
    private val breadcrumb = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
    private val breadcrumbScroll = horizontal(breadcrumb)
    private val searchPanel = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; visibility = GONE }
    private val search = ui.edit(tr("Search files…", "Поиск файлов…"))
    private val selectionPanel = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; visibility = GONE }
    private val selectionText = ui.text("", 13, DesktopUi.BLUE, true)
    private val header = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(DesktopUi.SETTINGS_TAB) }
    private val nameHeader = ui.text(tr("Name", "Имя"), 12, DesktopUi.MUTED, true)
    private val sizeHeader = ui.text(tr("Size", "Размер"), 12, DesktopUi.MUTED, true)
    private val dateHeader = ui.text(tr("Modified", "Изменён"), 12, DesktopUi.MUTED, true)
    private val sortButton=ui.text("↕",15,DesktopUi.BLUE,true).apply{gravity=Gravity.CENTER;contentDescription=tr("Sort files","Сортировка файлов");tooltipText=contentDescription;background=ui.clickBox(DesktopUi.HEADER,DesktopUi.EDGE);setOnClickListener{showSort(this)}}
    private var sortBy=SortBy.NAME
    private var descending=false
    private val status = ui.text("", 12, DesktopUi.MUTED).apply { maxLines = 2 }
    private val table = FrameLayout(context)
    private val list = RecyclerView(context)
    private val empty = ui.emptyState("").apply { visibility = GONE }
    private val adapter = ItemsAdapter()
    private var compact = false
    private var measured = false
    private var multi = false
    private var busy = true
    private var canUp = false
    private var canPaste = false
    private var canQuickStorage = false
    private var canQuickPrivate = false
    private var caseSensitive = false
    private var entries = emptyList<Entry>()
    private var selected = emptySet<File>()
    private var listingError: String? = null
    private var lastStatus = ""
    private lateinit var selectAll: TextView
    private lateinit var selectedActions: TextView
    private lateinit var finish: TextView

    init {
        orientation = VERTICAL
        setBackgroundColor(if(modern)DesktopUi.MODERN_BG else DesktopUi.WINDOW)
        val top = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(if(modern)DesktopUi.MODERN_SURFACE else DesktopUi.TOOL); setPadding(ui.dp(if(modern)16 else 10), 0, ui.dp(6), 0) }
        top.addView(ImageView(context).apply { setImageResource(R.drawable.prism_mobile_mark) }, LayoutParams(ui.dp(21), ui.dp(21)))
        top.addView(ui.text(if (folderPicker) tr("Choose folder — Prism Mobile", "Выбор папки — Prism Mobile")
            else tr("File manager — Prism Mobile", "Менеджер файлов — Prism Mobile"), if(modern)18 else 14, DesktopUi.TEXT, true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = if(modern)Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
            if(modern)setPadding(ui.dp(10),0,ui.dp(4),0)
        }, LayoutParams(0, -1, 1f))
        top.addView(actionView("×", 0) { commands.action("close") }.apply { contentDescription = tr("Close", "Закрыть") }, LayoutParams(ui.dp(if(modern)48 else 42), ui.dp(if(modern)48 else 36)))
        addView(top, LayoutParams(-1, ui.dp(if(modern)56 else 38)))
        divider()
        val mainPane=if(modern)ui.col() else this
        if(modern){
            val workspace=ui.row()
            val navigation=ui.col().apply{
                setPadding(ui.dp(8),ui.dp(10),ui.dp(8),ui.dp(8))
                background=modernSurface(DesktopUi.MODERN_SURFACE,radius=14)
            }
            navRail=navigation
            val scroller=ScrollView(context).apply{isFillViewport=true;visibility=GONE;addView(navigation,FrameLayout.LayoutParams(-1,-2))}
            navScroll=scroller
            workspace.addView(scroller,LayoutParams(ui.dp(172),-1).apply{setMargins(ui.dp(8),ui.dp(8),ui.dp(4),ui.dp(8))})
            workspace.addView(mainPane,LayoutParams(0,-1,1f))
            addView(workspace,LayoutParams(-1,0,1f))
        }
        mainPane.addView(toolScroll, LayoutParams(-1, ui.dp(if(modern)54 else 43)).apply { topMargin = ui.dp(3) })
        val location = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(10), ui.dp(3), ui.dp(10), ui.dp(3)) }
        location.addView(ImageView(context).apply { setImageResource(R.drawable.dc_prism_viewfolder) }, LayoutParams(ui.dp(22), ui.dp(22)).apply { marginEnd = ui.dp(6) })
        location.addView(breadcrumbScroll, LayoutParams(0, ui.dp(if(modern)48 else 37), 1f))
        location.addView(actionView(tr("Path", "Путь"), 0) { commands.action("path") }, LayoutParams(-2, ui.dp(if(modern)48 else 35)).apply { marginStart = ui.dp(5) })
        mainPane.addView(location, LayoutParams(-1, ui.dp(if(modern)54 else 43)))
        searchPanel.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(5))
        searchPanel.addView(search, LayoutParams(0, ui.dp(if(modern)48 else 37), 1f))
        val matchCase = actionView("Aa", 0) {
            caseSensitive = !caseSensitive
            commands.filter(search.text.toString(), caseSensitive)
        }.apply {
            contentDescription = tr("Case sensitive", "Учитывать регистр")
            tooltipText = contentDescription
        }
        matchCase.setOnClickListener {
            caseSensitive = !caseSensitive
            matchCase.background = ui.clickBox(if (caseSensitive) DesktopUi.SELECT else DesktopUi.PANEL,
                if (caseSensitive) DesktopUi.BLUE else DesktopUi.EDGE)
            matchCase.isSelected = caseSensitive
            commands.filter(search.text.toString(), caseSensitive)
        }
        searchPanel.addView(matchCase, LayoutParams(ui.dp(if(modern)48 else 45), ui.dp(if(modern)48 else 37)).apply { marginStart = ui.dp(5) })
        searchPanel.addView(actionView("×", 0) { closeSearch() }.apply { contentDescription = tr("Clear and close search", "Очистить и закрыть поиск") }, LayoutParams(ui.dp(if(modern)48 else 40), ui.dp(if(modern)48 else 37)).apply { marginStart = ui.dp(4) })
        mainPane.addView(searchPanel, LayoutParams(-1, -2))
        search.doAfterTextChanged { commands.filter(it?.toString().orEmpty(), caseSensitive) }

        selectionPanel.setPadding(ui.dp(10), ui.dp(3), ui.dp(10), ui.dp(4))
        selectionPanel.addView(selectionText, LayoutParams(0, -2, 1f))
        selectAll = actionView(tr("All", "Все"), 0) { commands.action("all") }
        selectedActions = actionView(tr("Actions", "Действия"), R.drawable.dc_prism_copy) { commands.action("selected") }
        selectionPanel.addView(selectAll, LayoutParams(-2, ui.dp(if(modern)48 else 35)).apply { marginStart = ui.dp(4) })
        selectionPanel.addView(selectedActions, LayoutParams(-2, ui.dp(if(modern)48 else 35)).apply { marginStart = ui.dp(4) })
        mainPane.addView(selectionPanel, LayoutParams(-1, -2))

        val filePane = ui.col().apply { background = if(modern)modernSurface(DesktopUi.MODERN_SURFACE) else ui.box(DesktopUi.TABLE, DesktopUi.EDGE) }
        if(modern){
            nameHeader.text=tr("Files and folders","Файлы и папки");nameHeader.textSize=15f;nameHeader.setTextColor(DesktopUi.TEXT)
            header.setBackgroundColor(Color.TRANSPARENT);header.setPadding(ui.dp(6),0,ui.dp(5),0)
            sortButton.background=modernClick(DesktopUi.MODERN_ELEVATED)
        }
        nameHeader.setPadding(ui.dp(12), 0, ui.dp(4), 0)
        sizeHeader.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        sizeHeader.setPadding(0, 0, ui.dp(8), 0)
        dateHeader.setPadding(ui.dp(8), 0, ui.dp(4), 0)
        header.addView(nameHeader, LayoutParams(0, -1, 1f))
        header.addView(sizeHeader, LayoutParams(ui.dp(98), -1))
        header.addView(dateHeader, LayoutParams(ui.dp(150), -1))
        header.addView(sortButton,LayoutParams(ui.dp(if(modern)48 else 36),-1))
        nameHeader.setOnClickListener{changeSort(SortBy.NAME)}
        sizeHeader.setOnClickListener{changeSort(SortBy.SIZE)}
        dateHeader.setOnClickListener{changeSort(SortBy.MODIFIED)}
        filePane.addView(header, LayoutParams(-1, ui.dp(if(modern)48 else 30)))
        if(!modern)filePane.addView(View(context).apply { setBackgroundColor(DesktopUi.EDGE) }, LayoutParams(-1, ui.dp(1)))
        list.layoutManager = LinearLayoutManager(context)
        list.adapter = adapter
        list.itemAnimator = null
        list.isVerticalScrollBarEnabled = true
        if(modern){list.clipToPadding=false;list.setPadding(ui.dp(4),ui.dp(3),ui.dp(4),ui.dp(4))}
        table.addView(list, FrameLayout.LayoutParams(-1, -1))
        table.addView(empty, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        filePane.addView(table, LayoutParams(-1, 0, 1f))
        mainPane.addView(filePane, LayoutParams(-1, 0, 1f).apply { setMargins(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(5)) })
        divider()
        val footer = ui.row().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4)); setBackgroundColor(if(modern)DesktopUi.MODERN_SURFACE else DesktopUi.TOOL) }
        footer.addView(status, LayoutParams(0, -2, 1f))
        finish = actionView(if (folderPicker) tr("Select folder", "Выбрать папку") else tr("Close", "Закрыть"), 0, primary = folderPicker) { commands.action("finish") }
        footer.addView(finish, LayoutParams(-2, ui.dp(if(modern)48 else 38)).apply { marginStart = ui.dp(6) })
        addView(footer, LayoutParams(-1, ui.dp(if(modern)58 else 46)))
        rebuildToolbar()
    }

    fun searchVisible() = searchPanel.visibility == VISIBLE
    fun showSearch() {
        searchPanel.visibility = VISIBLE
        search.requestFocus()
        post { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
    }
    fun closeSearch() {
        search.setText("")
        searchPanel.visibility = GONE
        search.clearFocus()
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(search.windowToken, 0)
    }

    fun setLocation(path: List<Pair<String, File>>) {
        breadcrumb.removeAllViews()
        path.forEachIndexed { index, (label, folder) ->
            if (index > 0) breadcrumb.addView(ui.text("›", 16, DesktopUi.MUTED).apply { gravity = Gravity.CENTER }, LayoutParams(ui.dp(16), -1))
            val current = index == path.lastIndex
            breadcrumb.addView(ui.text(label, 13, if (current) DesktopUi.TEXT else DesktopUi.BLUE, current).apply {
                setPadding(ui.dp(9), 0, ui.dp(9), 0); gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = ui.dp(220)
                background = if(modern)modernClick(if(current)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_ELEVATED) else ui.clickBox(if (current) DesktopUi.HEADER else DesktopUi.PANEL, DesktopUi.EDGE)
                contentDescription = label; tooltipText = label; isFocusable = true
                isEnabled = !current
                if (!current) setOnClickListener { commands.openFolder(folder) }
            }, LayoutParams(-2, ui.dp(if(modern)48 else 33)))
        }
        breadcrumbScroll.post { breadcrumbScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    fun update(items: List<Entry>, selection: Set<File>, selecting: Boolean, loading: Boolean,
               error: String?, upward: Boolean, paste: Boolean, quickStorage: Boolean, quickPrivate: Boolean, filterActive: Boolean) {
        val toolbarChanged = multi != selecting || busy != loading || canUp != upward || canPaste != paste ||
            canQuickStorage != quickStorage || canQuickPrivate != quickPrivate
        entries = sorted(items); selected = selection; multi = selecting; busy = loading; listingError = error
        canUp = upward; canPaste = paste; canQuickStorage = quickStorage; canQuickPrivate = quickPrivate
        if (toolbarChanged) rebuildToolbar()
        selectionPanel.visibility = if (multi) VISIBLE else GONE
        selectionText.text = tr("Selected: ${selection.size}", "Выбрано: ${selection.size}")
        selectAll.isEnabled = !busy && entries.any { it.kind == Kind.FOLDER || it.kind == Kind.FILE }
        selectedActions.isEnabled = !busy && selection.isNotEmpty()
        selectAll.alpha = if (selectAll.isEnabled) 1f else .45f
        selectedActions.alpha = if (selectedActions.isEnabled) 1f else .45f
        adapter.notifyDataSetChanged()
        val folders = items.count { it.kind == Kind.FOLDER }
        val files = items.size - folders
        lastStatus = when {
            busy -> tr("Loading…", "Загрузка…")
            error != null -> tr("Folder unavailable", "Папка недоступна")
            else -> tr("Folders: $folders  •  Files: $files", "Папок: $folders  •  Файлов: $files")
        }
        status.text = lastStatus
        empty.text = when {
            busy -> tr("Loading folder…", "Загрузка папки…")
            error != null -> error
            filterActive -> tr("No matching files", "Ничего не найдено")
            else -> tr("This folder is empty", "Папка пуста")
        }
        empty.visibility = if (busy || error != null || items.isEmpty()) VISIBLE else GONE
        list.visibility = if (busy || error != null || items.isEmpty()) INVISIBLE else VISIBLE
        finish.isEnabled = !folderPicker || (!busy && error == null)
        finish.alpha = if (finish.isEnabled) 1f else .5f
    }

    private data class Action(val id: String, val label: String, val icon: Int, val enabled: Boolean)
    private fun allActions() = buildList {
        add(Action("up", tr("Up", "Вверх"), R.drawable.dc_prism_viewfolder, canUp && !busy))
        add(Action("refresh", tr("Refresh", "Обновить"), R.drawable.dc_prism_refresh, !busy))
        if (!folderPicker) add(Action("import", tr("Add file", "Добавить файл"), R.drawable.dc_prism_new, !busy))
        add(Action("mkdir", tr("New folder", "Новая папка"), R.drawable.dc_prism_viewfolder, !busy))
        if (canPaste) add(Action("paste", tr("Paste", "Вставить"), R.drawable.dc_prism_copy, !busy))
        add(Action("search", tr("Search", "Поиск"), 0, !busy))
        if (allowMulti && !folderPicker) add(Action("multi", if (multi) tr("Cancel selection", "Снять выбор") else tr("Select", "Выделить"), 0, !busy))
        if (canQuickStorage) add(Action("device", tr("Device storage", "Память устройства"), R.drawable.dc_prism_viewfolder, !busy))
        if (canQuickPrivate) add(Action("private", tr("Launcher folder", "Папка лаунчера"), R.drawable.dc_prism_viewfolder, !busy))
    }
    private fun rebuildToolbar() {
        toolbar.removeAllViews()
        toolbar.setPadding(ui.dp(8), 0, ui.dp(8), 0)
        val actions = allActions()
        val railIds=setOf("up","refresh","device","private")
        val shownInRail=if(modern&&!compact)actions.filter{it.id in railIds} else emptyList()
        navRail?.apply{
            removeAllViews()
            addView(ui.text(tr("Navigation","Навигация"),13,DesktopUi.MUTED,true).apply{setPadding(ui.dp(8),ui.dp(4),ui.dp(8),ui.dp(8))})
            shownInRail.forEach{action->
                addView(actionView(action.label,action.icon){commands.action(action.id)}.apply{
                    gravity=Gravity.START or Gravity.CENTER_VERTICAL;isEnabled=action.enabled;alpha=if(action.enabled)1f else .45f;maxLines=2
                },LayoutParams(-1,ui.dp(52)).apply{bottomMargin=ui.dp(5)})
            }
        }
        val visible = if (compact) actions.filter { it.id in setOf("up", "search", "multi") }
            else if(modern)actions.filter{it !in shownInRail}
            else actions.filter { it.id !in setOf("device", "private") }
        visible.forEach { action ->
            val short=if(compact&&action.id=="multi"&&multi)tr("Done","Готово")else action.label
            val v = actionView(short, if (compact) 0 else action.icon) { commands.action(action.id) }.apply{contentDescription=action.label;tooltipText=action.label}
            v.isEnabled = action.enabled; v.alpha = if (action.enabled) 1f else .45f
            v.isSelected = action.id == "multi" && multi
            toolbar.addView(v, LayoutParams(if(compact)0 else -2, ui.dp(if(modern)48 else 37),if(compact)1f else 0f).apply { marginEnd = ui.dp(4) })
        }
        val other = actions.filter { it !in visible && it !in shownInRail }
        if (other.isNotEmpty()) {
            val more=actionView(tr("More ▾", "Ещё ▾"),0){}
            more.isEnabled=other.any{it.enabled}
            more.setOnClickListener{
                PrismMenu.show(more,tr("File actions","Действия с файлами"),other.map{entry->
                    PrismMenu.Item(entry.label,entry.icon,enabled=entry.enabled){commands.action(entry.id)}
                })
            }
            toolbar.addView(more,LayoutParams(if(compact)0 else -2,ui.dp(if(modern)48 else 37),if(compact)1f else 0f))
        }
    }

    private fun actionView(label: String, icon: Int, primary: Boolean = false, callback: () -> Unit): TextView =
        ui.text(label, 13, if (primary) DesktopUi.BLUE else DesktopUi.TEXT, primary).apply {
            gravity = Gravity.CENTER; maxLines = 1; setPadding(ui.dp(10), 0, ui.dp(10), 0)
            background = if(modern)modernClick(if(primary)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_ELEVATED,if(primary)DesktopUi.BLUE else DesktopUi.MODERN_ELEVATED) else ui.clickBox(if (primary) DesktopUi.SELECT else DesktopUi.HEADER, if (primary) DesktopUi.BLUE else DesktopUi.EDGE)
            if (icon != 0) context.getDrawable(icon)?.let { image ->
                image.setBounds(0, 0, ui.dp(18), ui.dp(18)); setCompoundDrawables(image, null, null, null)
                compoundDrawablePadding = ui.dp(6)
            }
            contentDescription = label; tooltipText = label; isFocusable = true; setOnClickListener { callback() }
        }

    private fun divider() { addView(View(context).apply { setBackgroundColor(DesktopUi.EDGE) }, LayoutParams(-1, ui.dp(1))) }
    private fun horizontal(content: View) = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false; isFillViewport = false
        addView(content, FrameLayout.LayoutParams(-2, -1))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val value = MeasureSpec.getSize(widthMeasureSpec) < ui.dp(600)
        if (!measured || compact != value) {
            measured = true; compact = value
            (toolbar.layoutParams as? FrameLayout.LayoutParams)?.width=if(compact)-1 else -2
            toolScroll.isFillViewport=compact
            sizeHeader.visibility = if (compact||modern) GONE else VISIBLE
            dateHeader.visibility = if (compact||modern) GONE else VISIBLE
            navScroll?.visibility=if(compact)GONE else VISIBLE
            rebuildToolbar()
            adapter.notifyDataSetChanged()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    enum class SortBy { NAME, SIZE, MODIFIED }
    private fun sorted(items:List<Entry>)=sortEntries(items,sortBy,descending)
    private fun changeSort(key:SortBy){
        if(sortBy==key)descending=!descending else {sortBy=key;descending=key!=SortBy.NAME}
        entries=sorted(entries);adapter.notifyDataSetChanged()
    }
    private fun showSort(anchor:View){
        val choices=listOf(SortBy.NAME to tr("Name","Имя"), SortBy.SIZE to tr("Size","Размер"),SortBy.MODIFIED to tr("Modified","Изменён"))
        val options=choices.flatMap{(key,label)->listOf(false,true).map{desc->
            PrismMenu.Item(label+if(desc) " ↓" else " ↑",0,selected=key==sortBy&&desc==descending){sortBy=key;descending=desc;entries=sorted(entries);adapter.notifyDataSetChanged()}
        }}
        PrismMenu.show(anchor,tr("Sort files","Сортировка файлов"),options)
    }
    companion object{
        /** Ordering is presentation-only; directories stay first and selection remains file-based. */
        fun sortEntries(items:List<Entry>,key:SortBy,descending:Boolean):List<Entry>{
            val primary=when(key){
                SortBy.NAME->compareBy<Entry,String>(String.CASE_INSENSITIVE_ORDER){it.file.name}
                SortBy.SIZE->compareBy<Entry>{it.size?:-1L}
                SortBy.MODIFIED->compareBy<Entry>{it.modified}
            }
            val ordered=if(descending)primary.reversed()else primary
            return items.sortedWith(compareBy<Entry>{it.kind!=Kind.FOLDER}.then(ordered).thenBy{it.file.name})
        }
    }

    private inner class ItemsAdapter : RecyclerView.Adapter<FileHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = FileHolder()
        override fun getItemCount() = entries.size
        override fun onBindViewHolder(holder: FileHolder, position: Int) { holder.bind(entries[position], position) }
    }
    private inner class FileHolder : RecyclerView.ViewHolder(ui.row()) {
        private val row = itemView as LinearLayout
        private val check = ui.text("", 18, DesktopUi.BLUE, true).apply { gravity = Gravity.CENTER }
        private val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        private val main = ui.col().apply { gravity = Gravity.CENTER_VERTICAL }
        private val name = ui.text("", 14).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }
        private val meta = ui.text("", 11, DesktopUi.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val sizeText = ui.text("", 12, DesktopUi.MUTED).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        private val date = ui.text("", 12, DesktopUi.MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val detailsButton=if(modern)ui.text("⋯",22,DesktopUi.MUTED,true).apply{
            gravity=Gravity.CENTER;isFocusable=true;background=modernClick(DesktopUi.MODERN_SURFACE)
        }else null
        init {
            row.gravity = Gravity.CENTER_VERTICAL; row.setPadding(ui.dp(8), 0, 0, 0)
            row.layoutParams = RecyclerView.LayoutParams(-1, ui.dp(36))
            row.addView(check, LayoutParams(ui.dp(28), -1))
            row.addView(icon, LayoutParams(ui.dp(if(modern)38 else 25), ui.dp(if(modern)38 else 25)).apply { marginEnd = ui.dp(if(modern)12 else 8) })
            main.addView(name, LayoutParams(-1, -2)); main.addView(meta, LayoutParams(-1, -2).apply { topMargin = ui.dp(3) })
            row.addView(main, LayoutParams(0, -1, 1f))
            sizeText.setPadding(0, 0, ui.dp(8), 0); date.setPadding(ui.dp(8), 0, ui.dp(4), 0)
            row.addView(sizeText, LayoutParams(ui.dp(98), -1)); row.addView(date, LayoutParams(ui.dp(150), -1))
            detailsButton?.let{row.addView(it,LayoutParams(ui.dp(48),ui.dp(48)).apply{marginStart=ui.dp(6);marginEnd=ui.dp(4)})}
        }
        fun bind(entry: Entry, index: Int) {
            val blocked = entry.kind == Kind.LINK || entry.kind == Kind.OTHER
            val checked = entry.file in selected
            row.layoutParams.height = ui.dp(if(modern)68 else if (compact) 52 else 40)
            if(modern){
                (row.layoutParams as RecyclerView.LayoutParams).setMargins(ui.dp(4),ui.dp(3),ui.dp(4),ui.dp(3))
                row.background=modernClick(if(checked)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_ELEVATED,
                    if(checked)DesktopUi.BLUE else DesktopUi.MODERN_ELEVATED)
                row.setPadding(ui.dp(12),ui.dp(4),0,ui.dp(4))
            }else row.background = ui.clickBox(if (checked) DesktopUi.SELECT else if (index % 2 == 0) DesktopUi.TABLE else DesktopUi.ALT,
                if (checked) DesktopUi.BLUE else if (index % 2 == 0) DesktopUi.TABLE else DesktopUi.ALT)
            row.isSelected = checked
            check.visibility = if (multi) VISIBLE else GONE
            check.text = if (checked) "☑" else "☐"
            check.alpha = if (blocked) .4f else 1f
            name.text = entry.file.name
            name.setTextColor(if (blocked) DesktopUi.MUTED else DesktopUi.TEXT)
            icon.setImageResource(when {
                entry.kind == Kind.FOLDER -> R.drawable.dc_prism_viewfolder
                entry.file.name.endsWith(".jar", true) -> R.drawable.dc_prism_java
                entry.file.name.endsWith(".zip", true) -> R.drawable.dc_prism_export
                entry.file.name.endsWith(".log", true) -> R.drawable.dc_prism_log
                entry.file.name.endsWith(".png", true) || entry.file.name.endsWith(".jpg", true) -> R.drawable.dc_prism_screenshots
                else -> R.drawable.dc_prism_notes
            })
            icon.alpha = if (blocked) .5f else 1f
            val size = when (entry.kind) {
                Kind.FOLDER -> "—"
                Kind.LINK -> tr("Link", "Ссылка")
                Kind.OTHER -> tr("Unavailable", "Недоступно")
                Kind.FILE -> Formatter.formatShortFileSize(context, entry.size ?: 0L)
            }
            val time = if (entry.modified > 0) SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(entry.modified)) else "—"
            sizeText.text = size; date.text = time
            meta.text = if (entry.kind == Kind.FOLDER) tr("Folder", "Папка") + "  ·  $time" else "$size  ·  $time"
            meta.visibility = if (compact||modern) VISIBLE else GONE
            sizeText.visibility = if (compact||modern) GONE else VISIBLE
            date.visibility = if (compact||modern) GONE else VISIBLE
            detailsButton?.apply{visibility=if(multi||blocked)GONE else VISIBLE;contentDescription=tr("Actions for ","Действия для ")+entry.file.name;setOnClickListener{if(!busy&&!blocked)commands.details(entry)}}
            row.contentDescription = "${entry.file.name}, $size, $time" + if (checked) tr(", selected", ", выбрано") else ""
            row.isEnabled = !blocked; row.isFocusable = !blocked
            row.setOnClickListener { if (!blocked) commands.open(entry) }
            row.setOnLongClickListener { if (!blocked) commands.details(entry); !blocked }
        }
    }
}
