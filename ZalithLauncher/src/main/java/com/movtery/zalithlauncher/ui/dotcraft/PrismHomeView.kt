package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.InputDevice
import android.view.ViewConfiguration
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.movtery.zalithlauncher.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Native, responsive Android implementation of the reference Prism 9.4 desktop main menu.
 * Nothing is rendered as a screenshot; every control is an accessible Android View.
 * The rendering class is independent of the launcher engine so its exact UI can be tested.
 */
class PrismHomeView(context: Context, private val listener: Listener, private val strings: Strings = Strings.forContext(context)) : LinearLayout(context) {
    data class Instance(val id:String,val title:String,val group:String,val icon:Drawable?,val customIcon:Boolean = false,val status:String="",val favorite:Boolean=false,val seconds:Long=0,val lastPlayed:Long=0,val gameDir:java.io.File?=null)
    data class Strings(
        val add:String,val folders:String,val settings:String,val help:String,val accounts:String,val ungrouped:String,
        val launch:String,val kill:String,val edit:String,val group:String,val folder:String,val export:String,val copy:String,val delete:String,val shortcut:String,
        val select:String,val empty:String,val playtime:String,val filter:String
    ) { companion object { fun forContext(c:Context):Strings {val ru=c.resources.configuration.locales[0].language=="ru";return if(ru) Strings("Добавить сборку","Папки","Настройки","Справка","Аккаунты","Без группы","Играть","Остановить","Редактировать","Сменить группу","Папка","Экспорт","Копировать","Удалить","Создать ярлык","Выберите сборку","Нет сборок. Добавьте Minecraft.","Время игры","Фильтр") else Strings("Add Instance","Folders","Settings","Help","Accounts","Ungrouped","Launch","Kill","Edit","Change Group","Folder","Export","Copy","Delete","Create Shortcut","Select an instance","No instances. Add Minecraft to get started.","Total playtime","Filter") } } }
    interface Listener { fun action(id:String);fun select(id:String);fun contextEdit(id:String)
        fun instanceAction(instance:String,command:String){select(instance);action(command)}
        fun sidebarWidthChanged(widthDp:Int){}
    }
    companion object {
        val CANVAS=Color.rgb(20,22,24); val PANEL=Color.rgb(32,35,38); val TOOL=Color.rgb(41,44,48)
        val LABEL=Color.rgb(27,30,33);val EDGE=Color.rgb(83,86,89);val RULE=Color.rgb(32,34,36)
        val TEXT=Color.rgb(242,242,242);val MUTED=Color.rgb(159,160,161);val BLUE=Color.rgb(61,174,233)
    }
    private var instances:List<Instance> = emptyList()
    private var selected:String?=null
    private var accountName=""
    private var totalSeconds=0L
    private var query=""
    private val modern=PrismAppearance.isModern(context)
    private val next=PrismAppearance.isNext(context)
    private val nova=PrismAppearance.isNova(context)
    private val pictureTools=next||nova
    private val novaUi=DesktopUi(context)
    private val nextOptions=if(next)PrismNextPreferences.get(context)else null
    private val nextAccent=nextOptions?.accent?.color?:if(nova)DesktopUi.NOVA_ACCENT else DesktopUi.BLUE
    private var nextDashboard:ScrollView?=null
    private var nextDashboardToggle:View?=null
    private var nextDashboardButtonText:TextView?=null
    private var nextMonitor:PrismNextMonitor?=null
    private var nextSkin:PrismNextSkinPreview?=null
    private var nextDashboardOpen=false
    private var nextDashboardWide=false
    private var nextWallpaper:ImageView?=null
    private var nextWallpaperGeneration=0
    @Volatile private var nextCoverGeneration=0
    private val nextCoverTargets=java.util.WeakHashMap<ImageView,Instance>()
    private val nextCoverRequested=java.util.WeakHashMap<ImageView,Boolean>()
    private val coverTask=Runnable{requestVisibleCovers()}
    private val nextExecutor by lazy{java.util.concurrent.ThreadPoolExecutor(0,1,15,java.util.concurrent.TimeUnit.SECONDS,java.util.concurrent.LinkedBlockingQueue<Runnable>())}
    private var nextPicturesActive=false
    private var nextMainWidth=0
    private var presentation=HomePresentation.Options(mode=if(modern)HomePresentation.Mode.LIST else HomePresentation.Mode.GRID)
    private var busy=false
    private fun tr(en:String,ru:String)=if(resources.configuration.locales[0].language=="ru")ru else en
    private val actionAnchors=mutableMapOf<String,View>()
    private val collapsed=mutableSetOf<String>()
    private var lastWidth=0
    private var lastHeight=0
    private val groupList=column()
    private val gridScroll=ScrollView(context)
    private val sidebarContent=column()
    private val sidebarScroll=ScrollView(context)
    private val sidebarSplitter=View(context).apply{
        contentDescription=tr("Resize instance action pane","Изменить ширину панели сборки")
        tooltipText=contentDescription
        background=DesktopInput.states(this,EDGE)
        pointerIcon=android.view.PointerIcon.getSystemIcon(context,android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
        visibility=GONE
    }
    private val gridArea=FrameLayout(context).apply{setBackgroundColor(CANVAS)}
    private val compactPanel=column().apply{setBackgroundColor(PANEL);visibility=GONE}
    private var compactHome=false
    private val body=row()
    private data class ToolbarItem(val id:String,val button:LinearLayout,val label:TextView,val fullWidth:Int,val compactWidth:Int)
    private val toolbarItems=mutableListOf<ToolbarItem>()
    private val cards=linkedMapOf<String,View>()
    private val menuAnchors=mutableMapOf<String,View>()
    private val desktopMenuBar=row().apply{setBackgroundColor(TOOL);gravity=Gravity.CENTER_VERTICAL;visibility=GONE}
    private val mouseClicks=DesktopInput.MouseClicks()

    private val accountButton:LinearLayout
    private val accountText:TextView
    private val timeText:TextView
    private val status:TextView
    private val sidebarRule=View(context)
    private val viewButton:LinearLayout
    private val filterField:EditText
    private val searchBar:LinearLayout
    private var modernNav:ScrollView?=null
    private var novaNav:LinearLayout?=null
    private var novaBottom:LinearLayout?=null
    private var novaWorkspace:LinearLayout?=null
    private var novaSplit:LinearLayout?=null
    private var novaDetail:ScrollView?=null
    private var novaDetailContent:LinearLayout?=null
    private var novaHeaderAccount:LinearLayout?=null
    private var novaNavAccount:LinearLayout?=null
    private var novaAdd:View?=null
    private var novaHeaderHelp:View?=null
    private var novaWide=false
    private var novaPortrait=false
    private var novaCoverView:ImageView?=null
    private val novaAnchors=mutableMapOf<String,View>()
    private var modernBrand:TextView?=null
    private var modernHomeLabel:TextView?=null
    private var modernHomeButton:LinearLayout?=null
    private var modernCount:TextView?=null
    private var modernContentWidth=0
    private var modernNavWidth=0
    private val modernBg=nextOptions?.backdrop?.color?:if(nova)DesktopUi.NOVA_BG else DesktopUi.MODERN_BG
    private val modernSurface=nextOptions?.panelColor?:if(nova)DesktopUi.NOVA_SURFACE else DesktopUi.MODERN_SURFACE
    private val modernElevated=nextOptions?.raisedColor?:if(nova)DesktopUi.NOVA_ELEVATED else DesktopUi.MODERN_ELEVATED
    private val modernSelected=nextOptions?.selectedColor?:if(nova)DesktopUi.NOVA_SELECTED else DesktopUi.MODERN_SELECTED
    private val modernInk=DesktopUi.MODERN_INK
    fun dp(n:Float)=(n*resources.displayMetrics.density).roundToInt()
    private fun d(n:Int)=dp(n.toFloat())
    private fun row()=LinearLayout(context).apply{orientation=HORIZONTAL}
    private fun column()=LinearLayout(context).apply{orientation=VERTICAL}
    private val regularFont by lazy { runCatching { Typeface.createFromAsset(context.assets,"dotcraft-fonts/NotoSans-Regular.ttf") }.getOrElse { Typeface.create("sans-serif",Typeface.NORMAL) } }
    private val boldFont by lazy { runCatching { Typeface.createFromAsset(context.assets,"dotcraft-fonts/NotoSans-Bold.ttf") }.getOrElse { Typeface.create("sans-serif",Typeface.BOLD) } }
    private fun txt(s:String,sp:Float=13f,color:Int=TEXT,bold:Boolean=false)=TextView(context).apply{ text=s;setTextColor(color);setTextSize(TypedValue.COMPLEX_UNIT_SP,sp);includeFontPadding=false;gravity=Gravity.CENTER_VERTICAL;typeface=if(bold)boldFont else regularFont }
    private fun duplicate(drawable:Drawable?):Drawable?=drawable?.constantState?.newDrawable(resources)?.mutate()?:drawable
    private fun chevron(px:Int=16,expanded:Boolean=false,color:Int=TEXT)=object:View(context){
        private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{this.color=color;style=android.graphics.Paint.Style.STROKE;strokeWidth=resources.displayMetrics.density*1.35f;strokeCap=android.graphics.Paint.Cap.ROUND;strokeJoin=android.graphics.Paint.Join.ROUND}
        override fun onDraw(canvas:android.graphics.Canvas){val cx=width/2f;val cy=height/2f;val a=d(if(expanded)6 else 5).toFloat();val b=d(if(expanded)3 else 2).toFloat();val path=android.graphics.Path().apply{moveTo(cx-a,cy-b);lineTo(cx,cy+b);lineTo(cx+a,cy-b)};canvas.drawPath(path,paint)}
    }.apply{layoutParams=LayoutParams(d(px),-1)}
    private fun solid(c:Int)=GradientDrawable().apply{setColor(c)}
    private fun click(c:Int,enabled:Boolean=true)=RippleDrawable(ColorStateList.valueOf(if(enabled)0x33FFFFFF else Color.TRANSPARENT),solid(c),null)
    private fun modernBox(c:Int,radius:Int=10,edge:Int=c)=GradientDrawable().apply{setColor(c);cornerRadius=d(radius.coerceIn(0,if(nova)24 else if(next)6 else 3)).toFloat();if(edge!=c)setStroke(d(1),edge)}
    private fun modernClick(c:Int,radius:Int=10,enabled:Boolean=true,edge:Int=c)=RippleDrawable(ColorStateList.valueOf(if(enabled)0x24FFFFFF else Color.TRANSPARENT),modernBox(c,radius,edge),modernBox(Color.WHITE,radius))
    private fun detach(v:View){(v.parent as? ViewGroup)?.removeView(v)}
    private fun icon(res:Int,px:Int)=ImageView(context).apply{setImageResource(if(nova)PrismNovaIcons.resolve(res)else res);scaleType=ImageView.ScaleType.FIT_CENTER;layoutParams=LayoutParams(d(px),d(px));importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    private fun divider(parent:LinearLayout,color:Int=EDGE,margin:Int=0){parent.addView(View(context).apply{setBackgroundColor(color)},LayoutParams(-1,d(1)).apply{setMargins(d(margin),0,d(margin),0)})}
    init {
        orientation=VERTICAL;background=solid(CANVAS)
        // Desktop title bar (real mobile window actions are supplied through the listener).
        val title=FrameLayout(context).apply{setBackgroundColor(TOOL)}
        title.addView(ImageView(context).apply{setImageResource(R.drawable.prism_mobile_mark);scaleType=ImageView.ScaleType.FIT_CENTER},FrameLayout.LayoutParams(d(18),d(18),Gravity.START or Gravity.CENTER_VERTICAL).apply{marginStart=d(6)})
        title.addView(txt("Prism Mobile 0.10.25",13f).apply{gravity=Gravity.CENTER;maxLines=1;ellipsize=TextUtils.TruncateAt.END},FrameLayout.LayoutParams(-1,-1,Gravity.CENTER).apply{leftMargin=d(84);rightMargin=d(84)})
        val windowActions=row().apply{gravity=Gravity.CENTER_VERTICAL}
        listOf("⌄" to "minimize","⌃" to "maximize","×" to "close").forEach{(glyph,action)->windowActions.addView(txt(glyph,17f).apply{gravity=Gravity.CENTER;background=click(TOOL);contentDescription=action;isFocusable=true;tooltipText=when(action){"minimize"->tr("Minimize","Свернуть");"maximize"->tr("Fullscreen / system bars","Полноэкранный режим");else->tr("Close","Закрыть")};if(!modern){background=DesktopInput.states(this,TOOL);DesktopInput.pointer(this)};setOnClickListener{listener.action(action)}},LayoutParams(d(25),-1))}
        title.addView(windowActions,FrameLayout.LayoutParams(-2,-1,Gravity.END or Gravity.CENTER_VERTICAL))
        addView(title,LayoutParams(-1,d(29)))
        if(!modern){
            listOf(
                tr("File","Файл") to "menu_file",
                tr("Instance","Сборка") to "menu_instance",
                tr("View","Вид") to "menu_view",
                tr("Tools","Инструменты") to "menu_tools",
                tr("Help","Справка") to "menu_help"
            ).forEach{(label,id)->
                val command=txt(label,12f).apply{
                    gravity=Gravity.CENTER;setPadding(d(12),0,d(12),0)
                    contentDescription=label;isFocusable=true
                    background=DesktopInput.states(this,TOOL)
                    DesktopInput.pointer(this);setOnClickListener{listener.action(id)}
                }
                menuAnchors[id]=command;desktopMenuBar.addView(command,LayoutParams(-2,-1))
            }
            addView(desktopMenuBar,LayoutParams(-1,d(27)))
        }

        val toolbar=row().apply{setBackgroundColor(TOOL);gravity=Gravity.CENTER_VERTICAL}
        val strip=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;isFillViewport=false}
        val tools=row().apply{gravity=Gravity.CENTER_VERTICAL}
        tool(tools,strings.add,R.drawable.dc_prism_new,129,false,"add",16)
        vline(tools);tool(tools,strings.folders,R.drawable.dc_prism_viewfolder,106,true,"folders",12)
        tool(tools,strings.settings,R.drawable.dc_prism_settings,90,false,"settings",12)
        tool(tools,strings.help,R.drawable.dc_prism_help,98,true,"help",12)
        strip.addView(tools,FrameLayout.LayoutParams(-2,-1));toolbar.addView(strip,LayoutParams(0,d(44),1f))
        viewButton=row().apply{
            gravity=Gravity.CENTER;setPadding(d(4),0,d(4),0);background=click(TOOL)
            contentDescription=tr("View and sort","Отображение и сортировка");tooltipText=contentDescription
            isFocusable=true;setOnClickListener{listener.action("view")}
            addView(icon(R.drawable.dc_prism_instance_settings,20))
            addView(chevron(14),LayoutParams(d(14),-1))
        }
        toolbar.addView(viewButton,LayoutParams(d(43),d(44)))
        accountButton=row().apply{gravity=Gravity.CENTER_VERTICAL;background=click(TOOL);setPadding(d(8),0,d(9),0);isFocusable=true;setOnClickListener{listener.action("accounts")}}
        accountButton.addView(icon(R.drawable.dc_prism_noaccount,22))
        accountText=txt(strings.accounts,13f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;maxWidth=d(145)};accountButton.addView(accountText,LayoutParams(-2,-1).apply{leftMargin=d(6)})
        accountButton.addView(chevron(20),LayoutParams(d(20),-1));toolbar.addView(accountButton,LayoutParams(-2,d(44)))
        addView(toolbar,LayoutParams(-1,d(44)));divider(this)
        // Reference ratio: 662 px grid / 140 px action sidebar at width 802 px.
        val gridColumn=column()
        searchBar=row().apply{setPadding(d(7),d(3),d(7),d(3));gravity=Gravity.CENTER_VERTICAL;visibility=GONE;setBackgroundColor(PANEL)}
        filterField=EditText(context).apply{setSingleLine(true);setTextSize(13f);setTextColor(TEXT);setHintTextColor(MUTED);hint=strings.filter;setPadding(d(6),0,d(6),0);background=solid(BGForInput())}
        filterField.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){query=s.toString();drawGrid();updateStatus()};override fun afterTextChanged(s:android.text.Editable?){}})
        searchBar.addView(filterField,LayoutParams(0,d(30),1f));searchBar.addView(txt("×",17f).apply{gravity=Gravity.CENTER;setOnClickListener{hideSearch()}},LayoutParams(d(32),d(30)));gridColumn.addView(searchBar)
        gridScroll.apply{isFillViewport=false;isVerticalScrollBarEnabled=true;setBackgroundColor(CANVAS);addView(groupList,FrameLayout.LayoutParams(-1,-2))};gridColumn.addView(gridScroll,LayoutParams(-1,0,1f));gridArea.addView(gridColumn,FrameLayout.LayoutParams(-1,-1))
        body.addView(gridArea,LayoutParams(0,-1,1f));sidebarScroll.setBackgroundColor(PANEL);sidebarScroll.isFillViewport=true;sidebarScroll.isVerticalScrollBarEnabled=false;sidebarContent.setPadding(d(6),0,d(6),0);sidebarContent.setBackgroundColor(PANEL);sidebarScroll.addView(sidebarContent,FrameLayout.LayoutParams(-1,-2));body.addView(sidebarSplitter,LayoutParams(d(6),-1));body.addView(sidebarScroll,LayoutParams(d(140),-1));body.addView(compactPanel,LayoutParams(-1,-2));addView(body,LayoutParams(-1,0,1f))
        // Keep only the real instance and playtime status line; no news banner.
        divider(this)
        val line=row().apply{setBackgroundColor(PANEL);setPadding(d(3),0,d(5),0);gravity=Gravity.CENTER_VERTICAL}
        status=txt("",12f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END};timeText=txt("",12f).apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL;maxLines=1;ellipsize=TextUtils.TruncateAt.END};line.addView(status,LayoutParams(0,-1,1f));line.addView(timeText,LayoutParams(-2,-1));addView(line,LayoutParams(-1,d(23)))
        if(nova)installNovaHome(windowActions,line) else if(modern)installModernHome(windowActions,line) else installSplitter()
        drawSide();updateStatus();
    }

    /** Nova: native list/detail workspace and a separate portrait navigation bar. */
    private fun installNovaHome(windowActions:LinearLayout,statusLine:View){
        removeAllViews();body.removeAllViews();background=solid(modernBg);body.setBackgroundColor(modernBg)
        isFocusableInTouchMode=true
        val nav=column().apply{background=novaUi.modernBox(DesktopUi.NOVA_SURFACE,0,DesktopUi.NOVA_EDGE);setPadding(d(8),d(6),d(8),d(6))}
        novaNav=nav
        val brand=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(4),0,d(2),0)}
        brand.addView(icon(R.drawable.prism_mobile_mark,30))
        val brandText=column().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(7),0,0,0)}
        brandText.addView(txt("Prism Mobile",14f,TEXT,true))
        brandText.addView(txt("Java Edition",10f,MUTED))
        brand.addView(brandText,LayoutParams(0,-2,1f));nav.addView(brand,LayoutParams(-1,d(43)))
        divider(nav,DesktopUi.NOVA_BG)
        val navItems=column()
        val navScroll=ScrollView(context).apply{isVerticalScrollBarEnabled=false;isFillViewport=false;addView(navItems,FrameLayout.LayoutParams(-1,-2))}
        nav.addView(navScroll,LayoutParams(-1,0,1f))
        fun section(name:String){navItems.addView(txt(name,10f,DesktopUi.NOVA_MUTED,true).apply{letterSpacing=.07f;setPadding(d(8),d(4),0,0)},LayoutParams(-1,d(23)))}
        fun navAction(label:String,res:Int,id:String,selected:Boolean=false):View{
            val b=row().apply{
                gravity=Gravity.CENTER_VERTICAL;setPadding(d(9),0,d(5),0);background=novaUi.novaSelection(selected);isFocusable=true
                contentDescription=label;tooltipText=label;isSelected=selected
                addView(icon(res,19).apply{imageTintList=android.content.res.ColorStateList.valueOf(if(selected)nextAccent else DesktopUi.NOVA_MUTED)})
                addView(txt(label,12.5f,if(selected)TEXT else DesktopUi.NOVA_MUTED,selected).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END},LayoutParams(0,-2,1f).apply{marginStart=d(8)})
                setOnClickListener{if(id=="library"){hideSearch();setGroupsExpanded(true);listener.action("clear_filters")}else listener.action(id)}
            }
            novaAnchors[id]=b;navItems.addView(b,LayoutParams(-1,d(42)));return b
        }
        NovaWorkspaceNav.routes(novaUi).forEach{r->NovaWorkspaceNav.section(novaUi,r.id)?.let{section(it)};navAction(r.label,r.icon,r.id,r.id=="library")}
        divider(nav,DesktopUi.NOVA_BG)
        novaNavAccount=row().apply{gravity=Gravity.CENTER_VERTICAL}
        nav.addView(novaNavAccount,LayoutParams(-1,d(43)))
        body.addView(nav,LayoutParams(d(180),-1))
        val workspace=column().apply{setBackgroundColor(modernBg)};novaWorkspace=workspace
        val header=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(9),0,d(8),0)}
        val titleColumn=column().apply{gravity=Gravity.CENTER_VERTICAL}
        titleColumn.addView(txt(tr("Instances","Сборки"),20f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        modernCount=txt("",10.5f,DesktopUi.NOVA_MUTED).apply{maxLines=1}
        titleColumn.addView(modernCount)
        header.addView(titleColumn,LayoutParams(0,-2,1f))
        val add=novaUi.button(strings.add,true){listener.action("add")}.apply{contentDescription=strings.add;novaUi.buttonIcon(this,R.drawable.nova_plus,true)}
        novaAdd=add;novaAnchors["add"]=add

        novaHeaderHelp=novaUi.button("?"){listener.action("help")}.apply{contentDescription=strings.help;tooltipText=strings.help}
        header.addView(novaHeaderHelp,LayoutParams(d(40),d(40)).apply{marginEnd=d(3)})
        novaHeaderAccount=row().apply{gravity=Gravity.CENTER_VERTICAL}
        header.addView(novaHeaderAccount,LayoutParams(-2,d(43)))
        detach(accountButton);accountButton.background=modernClick(modernElevated,13);novaHeaderAccount!!.addView(accountButton,LayoutParams(-2,-1))
        val version=txt(com.movtery.zalithlauncher.BuildConfig.VERSION_NAME,10f,MUTED)
        novaNavAccount!!.addView(version,LayoutParams(0,-1,1f))
        val more=novaUi.button("⋯"){listener.action("more_tools")}.apply{contentDescription=tr("More","Ещё");setPadding(0,0,0,0)}
        novaNavAccount!!.addView(more,LayoutParams(d(38),d(38)));novaAnchors["more_tools"]=more
        detach(windowActions)
        // Android back and system gestures remain usable; keep desktop window operations in one menu.
        val window=novaUi.button("⋯"){listener.action("window_options")}.apply{contentDescription=tr("Window actions","Действия окна")}
        novaAnchors["window_options"]=window;header.addView(window,LayoutParams(d(40),d(40)))
        workspace.addView(header,LayoutParams(-1,d(52)))
        searchBar.visibility=VISIBLE;searchBar.setBackgroundColor(modernBg);searchBar.setPadding(d(9),0,d(9),d(5))
        filterField.background=novaUi.fieldBox();filterField.setPadding(d(10),0,d(10),0)
        filterField.hint=tr("Search instances…","Поиск сборок…");filterField.contentDescription=filterField.hint
        val searchIcon=context.getDrawable(R.drawable.ic_search)?.mutate()?.apply{setTint(DesktopUi.NOVA_MUTED);setBounds(0,0,d(17),d(17))}
        filterField.setCompoundDrawablesRelative(searchIcon,null,null,null);filterField.compoundDrawablePadding=d(7)
        filterField.layoutParams=LayoutParams(0,d(40),1f)
        searchBar.getChildAt(1).apply{background=novaUi.commandBox();contentDescription=tr("Clear search","Очистить поиск");layoutParams=LayoutParams(d(40),d(40)).apply{marginStart=d(5)}}
        detach(viewButton);viewButton.background=novaUi.commandBox()
        searchBar.addView(viewButton,LayoutParams(d(44),d(40)).apply{marginStart=d(5)})
        searchBar.addView(add,LayoutParams(-2,d(42)).apply{marginStart=d(6)})
        detach(searchBar);workspace.addView(searchBar,LayoutParams(-1,d(45)));divider(workspace,modernBg,9)
        gridArea.setBackgroundColor(modernBg);gridScroll.setBackgroundColor(Color.TRANSPARENT)
        groupList.setPadding(d(8),0,d(8),d(4))
        val wallpaper=ImageView(context).apply{scaleType=ImageView.ScaleType.CENTER_CROP;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
        val dim=View(context).apply{setBackgroundColor(Color.argb(204,0,0,0));importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
        gridArea.addView(wallpaper,0,FrameLayout.LayoutParams(-1,-1));gridArea.addView(dim,1,FrameLayout.LayoutParams(-1,-1))
        wallpaper.visibility=GONE;dim.visibility=GONE;nextWallpaper=wallpaper;wallpaper.setTag(R.id.prism_native_widget,dim)
        val split=row().apply{gravity=Gravity.TOP};novaSplit=split
        split.addView(gridArea,LayoutParams(-1,-1))
        workspace.addView(split,LayoutParams(-1,0,1f))
        compactPanel.visibility=GONE;workspace.addView(compactPanel,LayoutParams(-1,-2))
        statusLine.setBackgroundColor(modernSurface);workspace.addView(statusLine,LayoutParams(-1,d(23)))
        body.addView(workspace,LayoutParams(0,-1,1f));addView(body,LayoutParams(-1,0,1f))
        val bottom=row().apply{setBackgroundColor(modernSurface);gravity=Gravity.CENTER_VERTICAL}
        novaBottom=bottom
        listOf(Triple(tr("Library","Сборки"),R.drawable.nova_library,"library"),Triple(tr("Mods","Моды"),R.drawable.nova_mods,"catalog"),Triple(tr("Skins","Скины"),R.drawable.nova_person,"next_skin"),Triple(tr("More","Ещё"),R.drawable.nova_gear,"more_tools")).forEach{(label,res,id)->
            val b=column().apply{
                gravity=Gravity.CENTER;background=novaUi.flatRow(id=="library");isFocusable=true;contentDescription=label
                addView(icon(res,22));addView(txt(label,10.5f,if(id=="library")TEXT else MUTED,id=="library").apply{gravity=Gravity.CENTER},LayoutParams(-1,-2))
                setOnClickListener{if(id=="library"){hideSearch();setGroupsExpanded(true);listener.action("clear_filters")}else listener.action(id)}
            };if(id=="more_tools")b.tag="nova_bottom_more";bottom.addView(b,LayoutParams(0,-1,1f))
        }
        addView(bottom,LayoutParams(-1,d(56)));bottom.visibility=GONE
        gridScroll.viewTreeObserver.addOnScrollChangedListener{scheduleCoverLoad()}
        requestFocus()
    }

    private fun adaptNovaViewport(w:Int,h:Int){
        novaPortrait=w<d(500)&&h>w
        val rail=!novaPortrait&&w<d(700)
        modernNavWidth=if(novaPortrait)0 else if(rail)d(58) else d(172)
        modernContentWidth=(w-modernNavWidth).coerceAtLeast(d(130))
        novaWide=!novaPortrait&&modernContentWidth>=d(575)
        val nav=novaNav!!
        nav.visibility=if(novaPortrait)GONE else VISIBLE;nav.layoutParams=LayoutParams(modernNavWidth,-1)
        // In unusually narrow landscape retain clickable buttons, hide only labels and headings.
        val navScroll=nav.getChildAt(2) as ScrollView
        val list=navScroll.getChildAt(0) as LinearLayout
        val brand=nav.getChildAt(0) as LinearLayout
        brand.getChildAt(1).visibility=if(rail)GONE else VISIBLE
        for(i in 0 until list.childCount){
            val child=list.getChildAt(i)
            if(child is LinearLayout){
                child.gravity=if(rail)Gravity.CENTER else Gravity.CENTER_VERTICAL
                child.getChildAt(1).visibility=if(rail)GONE else VISIBLE
                child.setPadding(if(rail)0 else d(9),0,if(rail)0 else d(5),0)
                child.layoutParams=LayoutParams(-1,d(if(h<d(500))33 else 42))
            }else {child.visibility=if(rail)GONE else VISIBLE;child.layoutParams=LayoutParams(-1,d(if(h<d(500))12 else 21))}
        }
        novaBottom?.visibility=if(novaPortrait)VISIBLE else GONE
        novaHeaderHelp?.visibility=if(novaPortrait)VISIBLE else GONE
        novaAdd?.let{it.layoutParams=LayoutParams(if(novaPortrait)d(42)else -2,d(40)).apply{marginEnd=d(5)};(it as? Button)?.let{button->button.text=if(novaPortrait)"+" else strings.add;if(novaPortrait)button.setCompoundDrawablesRelative(null,null,null,null)else novaUi.buttonIcon(button,R.drawable.nova_plus,true)}}
        val accountParent=novaHeaderAccount!!
        if(accountButton.parent!==accountParent){detach(accountButton);accountParent.addView(accountButton,LayoutParams(-2,-1))}
        accountText.visibility=if(novaPortrait)GONE else VISIBLE;accountText.maxWidth=d(96);accountButton.getChildAt(2).visibility=accountText.visibility;accountButton.contentDescription=accountText.text;accountButton.tooltipText=accountText.text
        novaNavAccount?.getChildAt(0)?.visibility=if(rail)GONE else VISIBLE
        val split=novaSplit!!
        split.removeAllViews();split.orientation=HORIZONTAL;split.addView(gridArea,LayoutParams(-1,-1))
        compactPanel.visibility=if(presentation.mode==HomePresentation.Mode.GRID)VISIBLE else GONE
        timeText.maxWidth=(modernContentWidth/2).coerceAtLeast(d(70))
        drawGrid();drawSide()
    }

    private fun drawNovaDetail(v:Instance?){
        compactPanel.removeAllViews()
        if(presentation.mode!=HomePresentation.Mode.GRID||v==null){compactPanel.visibility=GONE;return}
        compactPanel.visibility=VISIBLE;compactPanel.setBackgroundColor(modernBg)
        val bar=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(8),d(5),d(8),d(5))}
        bar.addView(txt(v.title,13f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END},LayoutParams(0,-2,1f))
        val edit=novaUi.button(strings.edit){listener.instanceAction(v.id,"edit")}.apply{isEnabled=!busy;contentDescription=tr("Edit ${v.title}","Редактировать: ${v.title}");novaUi.buttonIcon(this,R.drawable.nova_gear)}
        val play=novaUi.button(strings.launch,true){listener.instanceAction(v.id,"launch")}.apply{isEnabled=!busy;contentDescription=tr("Launch ${v.title}","Играть: ${v.title}")}
        val more=novaUi.button("⋯"){listener.contextEdit(v.id)}.apply{isEnabled=!busy;contentDescription=tr("Actions for ${v.title}","Действия: ${v.title}")}
        actionAnchors["launch"]=play;actionAnchors["edit"]=edit;actionAnchors["instance_more"]=more
        bar.addView(edit,LayoutParams(-2,d(44)).apply{marginEnd=d(5)});bar.addView(play,LayoutParams(-2,d(44)).apply{marginEnd=d(5)});bar.addView(more,LayoutParams(d(44),d(44)))
        compactPanel.addView(bar,LayoutParams(-1,-2))
    }
    /** The same engine actions and menu anchors in a mobile-first shell; Classic keeps its original hierarchy. */
    private fun installModernHome(windowActions:LinearLayout,statusLine:View){
        removeAllViews();body.removeAllViews()
        background=solid(modernBg);body.setBackgroundColor(modernBg)
        isFocusableInTouchMode=true
        val nav=column().apply{setPadding(d(7),d(8),d(7),d(6));setBackgroundColor(modernSurface)}
        val navScroll=ScrollView(context).apply{isFillViewport=true;isVerticalScrollBarEnabled=false;setBackgroundColor(modernSurface);addView(nav,FrameLayout.LayoutParams(-1,-2))}
        modernNav=navScroll
        val brand=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(6),0,d(4),0)}
        brand.addView(ImageView(context).apply{setImageResource(R.drawable.prism_mobile_mark);scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO},LayoutParams(d(29),d(29)))
        modernBrand=txt(if(next)"Prism Next" else "Prism Mobile",15f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(d(8),0,0,0)}
        brand.addView(modernBrand,LayoutParams(0,-1,1f));nav.addView(brand,LayoutParams(-1,d(44)).apply{bottomMargin=d(5)});divider(nav,EDGE)
        val homeLabel=tr("Instances","Сборки")
        modernHomeButton=row().apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(d(10),0,d(8),0);background=modernClick(modernSelected,12);isSelected=true;isFocusable=true
            contentDescription=homeLabel;tooltipText=homeLabel
            setOnClickListener{if(next&&!nextDashboardWide&&nextDashboardOpen){nextDashboardOpen=false;refreshDashboard()};hideSearch();setGroupsExpanded(true);listener.action("clear_filters")}
            addView(icon(R.drawable.dc_prism_minecraft,23))
        }
        modernHomeLabel=txt(homeLabel,13f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
        modernHomeButton!!.addView(modernHomeLabel,LayoutParams(0,-1,1f).apply{marginStart=d(8)})
        nav.addView(modernHomeButton,LayoutParams(-1,d(44)).apply{bottomMargin=d(2)})
        toolbarItems.forEach{item->
            detach(item.button);item.button.setPadding(d(10),0,d(8),0)
            item.button.background=modernClick(if(item.id=="add")modernElevated else Color.TRANSPARENT,0,edge=if(item.id=="add")DesktopUi.EDGE else Color.TRANSPARENT)
            item.label.setTextSize(TypedValue.COMPLEX_UNIT_SP,13f);item.label.maxLines=2
            nav.addView(item.button,LayoutParams(-1,d(44)))
        }
        if(next && (nextOptions!!.monitor||nextOptions.skin)){
            divider(nav,DesktopUi.EDGE)
            val label=tr("Dashboard","Мониторинг").takeIf{nextOptions.monitor}?:tr("Skin preview","Скин")
            val btn=row().apply{
                gravity=Gravity.CENTER_VERTICAL;setPadding(d(10),0,d(8),0);background=modernClick(Color.TRANSPARENT,0)
                contentDescription=label;tooltipText=label;isFocusable=true
                addView(icon(R.drawable.dc_prism_instance_settings,22))
                setOnClickListener{nextDashboardOpen=!nextDashboardOpen;refreshDashboard(true)}
            }
            nextDashboardButtonText=txt(label,13f,TEXT).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END}
            btn.addView(nextDashboardButtonText,LayoutParams(0,-1,1f).apply{marginStart=d(8)})
            nav.addView(btn,LayoutParams(-1,d(44)));nextDashboardToggle=btn
        }
        // Keep the existing primary navigation; Next adds a separate utility dashboard.
        nav.addView(View(context),LayoutParams(-1,0,1f))
        body.addView(navScroll,LayoutParams(d(170),-1))
        val workspace=column().apply{setBackgroundColor(modernBg)}
        val header=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(13),d(3),d(8),d(3))}
        val titleColumn=column().apply{gravity=Gravity.CENTER_VERTICAL}
        titleColumn.addView(txt(homeLabel,16f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        modernCount=txt("",11f,MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END};titleColumn.addView(modernCount)
        header.addView(titleColumn,LayoutParams(0,-2,1f))
        detach(accountButton);accountButton.background=modernClick(modernElevated,12);accountButton.setPadding(d(8),0,d(7),0)
        header.addView(accountButton,LayoutParams(-2,d(44)).apply{marginEnd=d(5)})
        detach(windowActions)
        for(i in 0 until windowActions.childCount){val action=windowActions.getChildAt(i);action.background=modernClick(modernBg,8);action.layoutParams=LayoutParams(d(30),d(44))}
        header.addView(windowActions,LayoutParams(-2,d(44)));workspace.addView(header,LayoutParams(-1,d(48)))
        // Search is always present in Modern; its close action clears the query rather than hiding it.
        searchBar.visibility=VISIBLE;searchBar.setBackgroundColor(modernBg);searchBar.setPadding(d(12),d(3),d(12),d(5))
        filterField.background=modernBox(modernSurface,12,modernElevated);filterField.setPadding(d(12),0,d(10),0)
        filterField.hint=tr("Search instances…","Поиск сборок…");filterField.contentDescription=filterField.hint
        val searchIcon=context.getDrawable(R.drawable.ic_search)?.mutate()?.apply{setTint(DesktopUi.NOVA_MUTED);setBounds(0,0,d(17),d(17))}
        filterField.setCompoundDrawablesRelative(searchIcon,null,null,null);filterField.compoundDrawablePadding=d(7)
        filterField.layoutParams=LayoutParams(0,d(44),1f)
        searchBar.getChildAt(1).apply{background=modernClick(modernElevated,10);contentDescription=tr("Clear search","Очистить поиск");layoutParams=LayoutParams(d(44),d(44)).apply{marginStart=d(5)}}
        detach(viewButton);viewButton.background=modernClick(modernElevated,10)
        searchBar.addView(viewButton,LayoutParams(d(48),d(44)).apply{marginStart=d(5)})
        gridArea.setBackgroundColor(modernBg);gridScroll.setBackgroundColor(modernBg);groupList.setPadding(d(10),0,d(10),d(4))
        if(next){
            // Image lies behind the instance rows, not behind editable text or Android windows.
            val wallpaper=ImageView(context).apply{scaleType=ImageView.ScaleType.CENTER_CROP;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
            val dim=View(context).apply{setBackgroundColor(Color.argb(255*nextOptions!!.imageDim/100,0,0,0));importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
            gridArea.addView(wallpaper,0,FrameLayout.LayoutParams(-1,-1));gridArea.addView(dim,1,FrameLayout.LayoutParams(-1,-1))
            wallpaper.visibility=GONE;dim.visibility=GONE;nextWallpaper=wallpaper
            wallpaper.setTag(R.id.prism_native_widget,dim)
            gridScroll.setBackgroundColor(Color.TRANSPARENT)
            val split=row().apply{gravity=Gravity.TOP}
            split.addView(gridArea,LayoutParams(0,-1,1f))
            if(nextOptions!!.monitor||nextOptions.skin){
                val content=column().apply{setPadding(d(9),d(4),d(9),d(6));setBackgroundColor(modernSurface)}
                content.addView(txt(tr("Workspace","Рабочая панель"),13f,TEXT,true).apply{setPadding(0,d(7),0,d(7))})
                divider(content,nextAccent)
                if(nextOptions.monitor){
                    nextMonitor=PrismNextMonitor(context).apply{setAccentColor(nextAccent)}
                    content.addView(nextMonitor,LayoutParams(-1,-2))
                }
                if(nextOptions.skin){
                    divider(content,DesktopUi.EDGE)
                    nextSkin=PrismNextSkinPreview(context){listener.action("next_skin")}
                    content.addView(nextSkin,LayoutParams(-1,-2))
                }
                val panel=ScrollView(context).apply{
                    isFillViewport=true;setBackgroundColor(modernSurface);addView(content,FrameLayout.LayoutParams(-1,-2))
                }
                split.addView(panel,LayoutParams(d(220),-1));nextDashboard=panel;panel.visibility=GONE
            }
            workspace.addView(split,LayoutParams(-1,0,1f))
            gridScroll.viewTreeObserver.addOnScrollChangedListener{scheduleCoverLoad()}
        }else workspace.addView(gridArea,LayoutParams(-1,0,1f))
        compactPanel.visibility=VISIBLE;compactPanel.background=solid(modernBg);workspace.addView(compactPanel,LayoutParams(-1,-2))
        statusLine.setBackgroundColor(modernSurface);workspace.addView(statusLine,LayoutParams(-1,d(24)))
        body.addView(workspace,LayoutParams(0,-1,1f));addView(body,LayoutParams(-1,0,1f))
        compactHome=true;requestFocus()
    }

    private fun BGForInput()=LABEL
    private fun vline(parent:LinearLayout){parent.addView(View(context).apply{setBackgroundColor(EDGE)},LayoutParams(d(1),d(34)).apply{topMargin=d(3);bottomMargin=d(3)})}
    private fun tool(parent:LinearLayout,text:String,res:Int,w:Int,dropdown:Boolean,id:String,start:Int){
        val b=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(start),0,d(5),0);background=if(!modern)DesktopInput.states(this,TOOL)else click(TOOL);isFocusable=true;contentDescription=text;DesktopInput.pointer(this);setOnClickListener{listener.action(id)}}
        val label=txt(text,12f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
        b.addView(icon(res,22))
        b.addView(label,LayoutParams(0,-1,1f).apply{leftMargin=d(3)})
        if(dropdown)b.addView(chevron(15),LayoutParams(d(15),-1))
        // The reference English widths are minimums, not hard limits for other languages.
        val measured=kotlin.math.ceil(label.paint.measureText(text)).toInt()+d(start+5+22+3+(if(dropdown)15 else 0))+d(2)
        val fullWidth=max(d(w),measured)
        // Collapse labels, not controls: the icon remains clickable and accessible.
        b.tooltipText=listOf(text,DesktopInput.hint(id)).filter{it.isNotBlank()}.joinToString("  ")
        toolbarItems.add(ToolbarItem(id,b,label,fullWidth,d(start+5+22+(if(dropdown)15 else 0))))
        parent.addView(b,LayoutParams(fullWidth,d(43)))
    }
    fun update(items:List<Instance>,selectedId:String?,account:String="",seconds:Long=0){instances=items;selected=selectedId;accountName=account;totalSeconds=seconds;accountText.text=account.ifBlank{strings.accounts};if(nova){accountButton.contentDescription=accountText.text;accountButton.tooltipText=accountText.text};drawGrid();drawSide();updateStatus();if(next)nextSkin?.reload()}
    fun setNextBenchmarkDirectory(dir:java.io.File?){nextMonitor?.setBenchmarkDirectory(dir)}
    fun refreshNextImages(){if(pictureTools){loadWallpaper();drawGrid();drawSide()}}
    private fun useMotion()=nextOptions?.motion==true&&android.animation.ValueAnimator.areAnimatorsEnabled()
    private fun refreshDashboard(animate:Boolean=false){
        val panel=nextDashboard?:return
        val show=if(nextDashboardWide)!nextDashboardOpen else nextDashboardOpen
        panel.visibility=if(show)VISIBLE else GONE
        panel.layoutParams=if(nextDashboardWide)LayoutParams(d(220),-1)else LayoutParams(0,-1,1f)
        gridArea.visibility=if(show&&!nextDashboardWide)GONE else VISIBLE
        nextDashboardToggle?.apply{isSelected=show;background=modernClick(if(show)modernSelected else Color.TRANSPARENT,0)}
        if(animate&&show&&useMotion()){panel.alpha=0f;panel.animate().alpha(1f).setDuration(150).start()}
        else {panel.animate().cancel();panel.alpha=1f}
        nextMainWidth=(modernContentWidth-if(nextDashboardWide&&show)d(220)else 0).coerceAtLeast(d(130))
        drawGrid()
    }
    private fun loadWallpaper(){
        val view=nextWallpaper?:return
        if(!nextPicturesActive)return
        val generation=++nextWallpaperGeneration
        val app=context.applicationContext?:context
        nextExecutor.execute{
            val bmp=PrismNextCovers.loadBackdrop(app)
            view.post {
                if(generation!=nextWallpaperGeneration||!nextPicturesActive)return@post
                view.setImageBitmap(bmp);view.visibility=if(bmp!=null)VISIBLE else GONE
                (view.getTag(R.id.prism_native_widget) as? View)?.visibility=view.visibility
            }
        }
    }
    private fun scheduleCoverLoad(){
        if(!pictureTools||(next&&nextOptions?.covers!=true)||!nextPicturesActive)return
        removeCallbacks(coverTask);postDelayed(coverTask,75)
    }
    private fun coverTarget(image:ImageView,instance:Instance){
        if(!pictureTools||(next&&nextOptions?.covers!=true))return
        nextCoverTargets[image]=instance;scheduleCoverLoad()
    }
    private fun requestVisibleCovers(){
        if(!nextPicturesActive||gridArea.visibility!=VISIBLE)return
        val app=context.applicationContext?:context
        for((image,item) in nextCoverTargets.toMap()){
            if(nextCoverRequested[image]==true||!image.isAttachedToWindow||!image.getGlobalVisibleRect(android.graphics.Rect()))continue
            nextCoverRequested[image]=true
            val target=java.lang.ref.WeakReference(image)
            val generation=nextCoverGeneration
            nextExecutor.execute{
                if(generation!=nextCoverGeneration)return@execute
                val bitmap=PrismNextCovers.load(app,item.id)?:item.gameDir?.let{PrismNextCovers.recentScreenshot(java.io.File(it,"screenshots"))}
                post{
                    val v=target.get()?:return@post
                    if(generation!=nextCoverGeneration||!nextPicturesActive||!v.isAttachedToWindow||nextCoverTargets[v]?.id!=item.id)return@post
                    if(bitmap!=null){v.scaleType=ImageView.ScaleType.CENTER_CROP;v.setImageBitmap(bitmap)}
                }
            }
        }
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();if(pictureTools){
        nextPicturesActive=true;loadWallpaper();scheduleCoverLoad()
        if(useMotion()){alpha=0f;animate().alpha(1f).setDuration(150).start()}
    }}
    override fun onDetachedFromWindow(){if(pictureTools){
        nextPicturesActive=false;nextWallpaperGeneration++;nextCoverGeneration++;removeCallbacks(coverTask);animate().cancel();alpha=1f
        nextCoverRequested.clear()
    };super.onDetachedFromWindow()}
    fun menuAnchor(id:String):View=if(!modern&&menuAnchors[id]?.isShown==true)menuAnchors.getValue(id)else if(nova&&id=="more_tools"&&novaPortrait)novaBottom?.findViewWithTag<View>("nova_bottom_more")?:this else if(nova&&id=="help"&&novaHeaderHelp?.visibility==VISIBLE)novaHeaderHelp!! else if(nova&&id=="help")novaAnchors["more_tools"]?:this else if(nova&&id in setOf("launch_options","export_options"))actionAnchors["instance_more"]?:this else if(nova&&novaAnchors.containsKey(id))novaAnchors.getValue(id)else when(id){"accounts"->accountButton;"view"->viewButton;else->toolbarItems.firstOrNull{it.id==id}?.button?:actionAnchors[id]?:cards[id]?:this}
    fun setBusy(value:Boolean){if(busy==value)return;busy=value;mouseClicks.reset();if(nova)drawGrid();drawSide();updateStatus()}
    fun setPresentation(options:HomePresentation.Options){
        if(presentation==options)return
        val resize=options.sidebarWidthDp!=presentation.sidebarWidthDp
        presentation=options
        updateMenuBar()
        if(!modern&&resize&&lastWidth>0){adaptViewport(lastWidth,lastHeight);requestLayout()}
        viewButton.background=if(modern)modernClick(if(options.favoritesOnly)modernSelected else modernElevated,10,edge=if(options.favoritesOnly)nextAccent else modernElevated)else click(if(options.favoritesOnly)BLUE else TOOL)
        drawGrid();if(nova)drawSide();updateStatus()
    }
    fun setGroupsExpanded(expanded:Boolean){
        collapsed.clear()
        if(!expanded)collapsed.addAll(instances.map{if(nova&&it.favorite)tr("Pinned","Закреплённые")else it.group.ifBlank{strings.ungrouped}})
        drawGrid()
    }
    private fun hideSearch(){
        filterField.setText("");filterField.clearFocus()
        val manager=context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        filterField.windowToken?.let{manager?.hideSoftInputFromWindow(it,0)}
        searchBar.visibility=if(modern)VISIBLE else GONE
        if(modern)requestFocus()
    }
    fun showSearch(){
        searchBar.visibility=VISIBLE;filterField.requestFocus()
        filterField.post{if(searchBar.visibility==VISIBLE&&filterField.hasFocus()&&filterField.windowToken!=null)
            context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(filterField,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)}
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        val width=View.MeasureSpec.getSize(widthMeasureSpec)
        if(width>0){
            val height=View.MeasureSpec.getSize(heightMeasureSpec)
            if(width!=lastWidth||height!=lastHeight)adaptViewport(width,height)
            if(nova){super.onMeasure(widthMeasureSpec,heightMeasureSpec);return}
            if(modern){
                // No desktop toolbar compaction in Modern: the nav adapts independently.
                val accountLabelWidth=max(d(54),min(d(132),modernContentWidth/4))
                accountText.maxWidth=accountLabelWidth
                accountText.visibility=if(modernContentWidth>=d(480))VISIBLE else GONE
                accountButton.getChildAt(2).visibility=if(modernContentWidth>=d(480))VISIBLE else GONE
                accountButton.contentDescription=accountText.text;accountButton.tooltipText=accountText.text
                super.onMeasure(widthMeasureSpec,heightMeasureSpec);return
            }
            // Measure before layout so the viewport never cuts a label in half.
            val accountMax=max(d(52),min(d(145),width/3-d(45)))
            if(accountText.maxWidth!=accountMax)accountText.maxWidth=accountMax
            if(accountButton.contentDescription!=accountText.text){
                accountButton.contentDescription=accountText.text
                accountButton.tooltipText=accountText.text
            }
            val accountLabelWidth=min(accountMax,kotlin.math.ceil(accountText.paint.measureText(accountText.text.toString())).toInt())
            // Include separately rounded fixed-width children and a small rounding margin.
            var required=toolbarItems.sumOf{it.fullWidth}+d(43)+2*d(1)+d(8)+d(9)+d(22)+d(20)+d(6)+accountLabelWidth+d(2)
            val compactAccount=required>width
            if(compactAccount)required-=d(6)+accountLabelWidth
            val compact=mutableSetOf<String>()
            for(id in listOf("help","folders","settings","add")){
                if(required<=width)break
                val item=toolbarItems.first{it.id==id}
                compact.add(id)
                required-=item.fullWidth-item.compactWidth
            }
            val visibility=if(compactAccount)GONE else VISIBLE
            if(accountText.visibility!=visibility)accountText.visibility=visibility
            toolbarItems.forEach{item->
                val small=item.id in compact
                val visible=if(small)GONE else VISIBLE
                val itemWidth=if(small)item.compactWidth else item.fullWidth
                if(item.label.visibility!=visible)item.label.visibility=visible
                if(item.button.layoutParams.width!=itemWidth)item.button.layoutParams.width=itemWidth
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
    /** Reflow before child measurement, including initially unattached/recreated views. */
    private fun adaptViewport(w:Int,h:Int){
        lastWidth=w;lastHeight=h
        updateMenuBar()
        if(nova){adaptNovaViewport(w,h);return}
        if(modern){adaptModernViewport(w,h);return}
        timeText.maxWidth=(w/2).coerceAtLeast(d(90))
        val russian=resources.configuration.locales[0].language=="ru"
        val minSide=if(russian)d(155)else d(122)
        val maxSide=min(d(320),max(d(100),w/2))
        val defaultWidth=(w*.17456f).roundToInt().coerceIn(min(minSide,maxSide),min(d(184),maxSide))
        val sw=if(presentation.sidebarWidthDp>0)d(presentation.sidebarWidthDp).coerceIn(min(minSide,maxSide),maxSide)else defaultWidth
        val portrait=w<d(470)&&h>w
        compactHome=portrait
        body.orientation=if(portrait)VERTICAL else HORIZONTAL
        gridArea.layoutParams=if(portrait)LayoutParams(-1,0,1f)else LayoutParams(0,-1,1f)
        sidebarScroll.layoutParams=LayoutParams(sw,-1)
        sidebarScroll.visibility=if(portrait)GONE else VISIBLE
        sidebarSplitter.visibility=if(portrait||w<d(560))GONE else VISIBLE
        compactPanel.visibility=if(portrait)VISIBLE else GONE
        drawGrid();drawSide()
    }
    private fun adaptModernViewport(w:Int,h:Int){
        val rail=if(next)when(nextOptions!!.navigation){
            PrismNextPreferences.Navigation.ICONS->true
            PrismNextPreferences.Navigation.FULL->w<d(520)
            PrismNextPreferences.Navigation.AUTO->w<d(600)
        }else w<d(600)
        modernNavWidth=if(rail)d(58)else if(w<d(760))d(162)else d(180)
        modernContentWidth=(w-modernNavWidth).coerceAtLeast(d(130))
        modernNav?.layoutParams=LayoutParams(modernNavWidth,-1)
        modernBrand?.visibility=if(rail)GONE else VISIBLE
        modernHomeLabel?.visibility=if(rail)GONE else VISIBLE
        modernHomeButton?.apply{gravity=if(rail)Gravity.CENTER else Gravity.CENTER_VERTICAL;setPadding(if(rail)0 else d(10),0,if(rail)0 else d(8),0)}
        toolbarItems.forEach{item->
            item.label.visibility=if(rail)GONE else VISIBLE
            if(item.button.childCount>2)item.button.getChildAt(2).visibility=if(rail)GONE else VISIBLE
            item.button.gravity=if(rail)Gravity.CENTER else Gravity.CENTER_VERTICAL
            item.button.setPadding(if(rail)0 else d(10),0,if(rail)0 else d(8),0)
        }
        timeText.maxWidth=(modernContentWidth/2).coerceAtLeast(d(70))
        if(next){
            val wasWide=nextDashboardWide
            nextDashboardWide=modernContentWidth>=d(690)
            if(wasWide!=nextDashboardWide)nextDashboardOpen=false
            nextDashboardButtonText?.visibility=if(rail)GONE else VISIBLE
            (nextDashboardToggle as? LinearLayout)?.apply{gravity=if(rail)Gravity.CENTER else Gravity.CENTER_VERTICAL;setPadding(if(rail)0 else d(10),0,if(rail)0 else d(8),0)}
            nextMainWidth=modernContentWidth
            refreshDashboard()
        }
        drawGrid();drawSide()
    }
    private fun installSplitter(){
        var startX=0f
        var startWidth=0
        sidebarSplitter.setOnTouchListener{view,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    startX=event.rawX;startWidth=sidebarScroll.layoutParams.width
                    view.parent.requestDisallowInterceptTouchEvent(true);view.isPressed=true;true
                }
                MotionEvent.ACTION_MOVE->{
                    val minWidth=d(if(resources.configuration.locales[0].language=="ru")155 else 122)
                    val maxWidth=min(d(320),lastWidth/2).coerceAtLeast(minWidth)
                    sidebarScroll.layoutParams.width=(startWidth+startX-event.rawX).roundToInt().coerceIn(minWidth,maxWidth)
                    sidebarScroll.requestLayout();true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                    view.isPressed=false;view.parent.requestDisallowInterceptTouchEvent(false)
                    if(event.actionMasked==MotionEvent.ACTION_CANCEL){sidebarScroll.layoutParams.width=startWidth;sidebarScroll.requestLayout()}
                    else{
                        val widthDp=(sidebarScroll.layoutParams.width/resources.displayMetrics.density).roundToInt()
                        presentation=presentation.copy(sidebarWidthDp=widthDp)
                        listener.sidebarWidthChanged(widthDp)
                    }
                    drawGrid();drawSide();requestLayout();true
                }
                else->false
            }
        }
    }
    private fun updateMenuBar(){
        desktopMenuBar.visibility=if(!modern&&presentation.menuBar&&lastWidth>=d(560)&&lastHeight>=d(310))VISIBLE else GONE
    }
    private fun bindClassicInstance(view:View,v:Instance){
        var mouseClick=false
        view.isFocusable=true
        view.tooltipText=v.status.takeIf{it.isNotBlank()}?.let{v.title+" · "+it}?:v.title
        DesktopInput.pointer(view)
        // The first click selects; only a second primary MOUSE click launches.
        // Classic redraws on selection, so remember the identity in the parent.
        view.setOnTouchListener{_,event->
            if(event.actionMasked==MotionEvent.ACTION_DOWN){
                mouseClick=event.isFromSource(InputDevice.SOURCE_MOUSE)&&
                    event.buttonState and MotionEvent.BUTTON_SECONDARY==0
            }else if(event.actionMasked==MotionEvent.ACTION_CANCEL)mouseClick=false
            false
        }
        view.setOnClickListener {
            if(busy)return@setOnClickListener
            val restoreFocus=mouseClick||view.hasFocus()
            val doubleClick=mouseClicks.register(v.id,mouseClick,SystemClock.uptimeMillis(),ViewConfiguration.getDoubleTapTimeout().toLong())
            mouseClick=false
            if(doubleClick)listener.instanceAction(v.id,"launch")else {
                listener.select(v.id)
                // Selection may rebuild the entire tile grid; restore desktop focus to its new row.
                if(restoreFocus)cards[v.id]?.requestFocusFromTouch()
            }
        }
        view.setOnLongClickListener{if(!busy){mouseClicks.reset();listener.contextEdit(v.id);true}else false}
        view.setOnContextClickListener{if(!busy){mouseClicks.reset();listener.contextEdit(v.id);true}else false}
        view.setOnKeyListener{_,key,event->
            when{
                event.action!=KeyEvent.ACTION_DOWN||event.repeatCount!=0->false
                !event.hasNoModifiers()->false
                key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER->{
                    if(!busy)listener.instanceAction(v.id,"launch")
                    true
                }
                key==KeyEvent.KEYCODE_MENU->{
                    if(!busy)listener.contextEdit(v.id)
                    true
                }
                key in setOf(KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)->{
                    val direction=when(key){KeyEvent.KEYCODE_DPAD_UP->View.FOCUS_UP;KeyEvent.KEYCODE_DPAD_DOWN->View.FOCUS_DOWN;KeyEvent.KEYCODE_DPAD_LEFT->View.FOCUS_LEFT;else->View.FOCUS_RIGHT}
                    val target=view.focusSearch(direction)
                    val id=cards.entries.firstOrNull{it.value===target}?.key
                    if(id!=null&&!busy){
                        listener.select(id)
                        cards[id]?.requestFocus()
                        true
                    }else false
                }
                else->false
            }
        }
        if(presentation.mode==HomePresentation.Mode.GRID)view.background=DesktopInput.states(view,CANVAS)
        else view.background=DesktopInput.states(view,if(v.id==selected)Color.rgb(33,66,85) else LABEL)
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        if(!modern){
            val focused=findFocus()
            if(event.keyCode==KeyEvent.KEYCODE_ESCAPE&&event.action==KeyEvent.ACTION_DOWN&&event.repeatCount==0&&event.hasNoModifiers()&&searchBar.visibility==VISIBLE){
                hideSearch()
                selected?.let{cards[it]?.requestFocusFromTouch()}
                return true
            }
            val command=DesktopInput.command(event,focused is EditText)
            if(command!=null){
                if(command=="find"){showSearch();return true}
                if(busy)return true
                if(DesktopInput.needsInstance(command)&&selected==null)return true
                listener.action(command);return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
    private fun drawGrid(){if(modern){drawModernGrid();return};val currentY=gridScroll.scrollY;groupList.removeAllViews();cards.clear();val filtered=HomePresentation.filtered(instances,presentation,query);val rows=filtered.groupBy{it.group.ifBlank{strings.ungrouped}}.toMutableMap();val names=(listOf(strings.ungrouped)+rows.keys.filter{it!=strings.ungrouped}.sorted()).distinct();val width=(lastWidth.takeIf{it>0}?:resources.displayMetrics.widthPixels)-(if(compactHome)0 else (sidebarScroll.layoutParams?.width?:d(140))+(if(sidebarSplitter.visibility==VISIBLE)d(6)else 0));val tileW=min(d(105),(width-d(12)).coerceAtLeast(1));val columns=max(1,(width-d(12))/tileW)
        names.forEach{g->val items=rows[g].orEmpty();if(items.isEmpty()&&(g!=strings.ungrouped||filtered.isNotEmpty()||query.isNotBlank()||presentation.favoritesOnly))return@forEach;val groupHeader=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(8),0,d(6),0);background=click(CANVAS);isFocusable=true;setOnClickListener{if(!collapsed.add(g))collapsed.remove(g);drawGrid()}}
            groupHeader.addView(if(g in collapsed&&query.isBlank())txt("›",19f,MUTED).apply{gravity=Gravity.CENTER} else chevron(18,true,MUTED),LayoutParams(d(18),-1));groupHeader.addView(txt(g,13.5f,MUTED,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;maxWidth=max(d(80),width-d(80))},LayoutParams(-2,-1).apply{leftMargin=d(6)});groupHeader.addView(View(context).apply{setBackgroundColor(RULE)},LayoutParams(0,d(2),1f).apply{leftMargin=d(10)});if(g==strings.ungrouped)groupHeader.translationY=d(5).toFloat();groupList.addView(groupHeader,LayoutParams(-1,d(32)))
            if((g !in collapsed||query.isNotBlank())&&presentation.mode==HomePresentation.Mode.LIST){items.forEach{item->addListItem(item)}}
            else if(g !in collapsed||query.isNotBlank())items.chunked(columns).forEach{chunk->val r=row().apply{setPadding(d(6),0,d(6),0)};val rowHeight=if(chunk.all{it.customIcon})96 else 106;groupList.addView(r,LayoutParams(-1,d(rowHeight)));chunk.forEach{v->val card=column().apply{gravity=Gravity.CENTER_HORIZONTAL;setPadding(0,d(if(v.customIcon)2 else 8),d(5),0);isFocusable=true;contentDescription=v.title};bindClassicInstance(card,v);cards[v.id]=card;val box=FrameLayout(context);val icon=ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER};if(v.id==selected&&!v.customIcon)icon.setColorFilter(0x503DAEE9,android.graphics.PorterDuff.Mode.SRC_ATOP);box.addView(icon,FrameLayout.LayoutParams(d(48),d(48),Gravity.CENTER));if(v.favorite)box.addView(txt("★",16f,0xFFFFC857.toInt(),true).apply{gravity=Gravity.CENTER},FrameLayout.LayoutParams(d(22),d(22),Gravity.TOP or Gravity.END));card.addView(box,LayoutParams(-1,d(48)));val label=txt(v.title,13f).apply{gravity=Gravity.CENTER;maxLines=2;ellipsize=TextUtils.TruncateAt.END;setBackgroundColor(if(v.id==selected)BLUE else LABEL);setPadding(d(2),d(3),d(2),d(3))};card.addView(label,LayoutParams(-1,-2).apply{topMargin=d(if(v.customIcon)4 else 5)});r.addView(card,LayoutParams(tileW,-1))} }
        }
        if(instances.isEmpty()){val empty=column().apply{gravity=Gravity.CENTER;setPadding(d(6),d(33),d(6),0)};empty.addView(icon(R.drawable.dc_prism_new,40));empty.addView(txt(strings.empty,13f,MUTED).apply{gravity=Gravity.CENTER;setPadding(0,d(10),0,d(12))});empty.addView(txt(strings.add,13f).apply{gravity=Gravity.CENTER;setPadding(d(14),d(8),d(14),d(8));background=click(TOOL);setOnClickListener{listener.action("add")}},LayoutParams(-2,-2));groupList.addView(empty,LayoutParams(-1,-2))}else if(filtered.isEmpty()){
            val empty=column().apply{gravity=Gravity.CENTER;setPadding(d(12),d(32),d(12),d(12))}
            empty.addView(txt(if(presentation.favoritesOnly)tr("No favorite instances match","Нет избранных сборок по запросу") else tr("No matching instances","Сборки не найдены"),14f,MUTED).apply{gravity=Gravity.CENTER})
            empty.addView(txt(tr("Clear filters","Сбросить фильтры"),13f,BLUE,true).apply{setPadding(d(10),d(12),d(10),d(12));setOnClickListener{filterField.setText("");listener.action("clear_filters")}},LayoutParams(-2,-2))
            groupList.addView(empty,LayoutParams(-1,-2))
        };gridScroll.post{gridScroll.scrollTo(0,currentY)}
    }
    /** Grouped resource list and optional grid use the original instance identifiers and selection callbacks. */
    private fun drawModernGrid(){
        val currentY=gridScroll.scrollY;groupList.removeAllViews();cards.clear();if(nova)actionAnchors.clear();if(pictureTools){nextCoverGeneration++;nextCoverTargets.clear();nextCoverRequested.clear();if(nova)novaCoverView?.let{img->instances.find{it.id==selected}?.let{coverTarget(img,it)}}}
        val filtered=HomePresentation.filtered(instances,presentation,query)
        modernCount?.text=tr("${filtered.size} of ${instances.size}","${filtered.size} из ${instances.size}")
        val pinned=tr("Pinned","Закреплённые")
        val rows=filtered.groupBy{if(nova&&it.favorite)pinned else it.group.ifBlank{strings.ungrouped}}
        val names=((if(nova)listOf(pinned)else emptyList())+listOf(strings.ungrouped)+rows.keys.filter{it!=strings.ungrouped&&(!nova||it!=pinned)}.sorted()).distinct()
        val width=((if(next)nextMainWidth else modernContentWidth).takeIf{it>0}?:resources.displayMetrics.widthPixels-d(170)).coerceAtLeast(d(130))
        val columns=max(1,(width-d(20))/d(if(next && nextOptions!!.covers && !nextOptions.compact)166 else 112))
        names.forEach{g->
            val items=rows[g].orEmpty();if(items.isEmpty())return@forEach
            val closed=g in collapsed&&query.isBlank()
            val header=row().apply{
                gravity=Gravity.CENTER_VERTICAL;setPadding(d(5),0,d(7),0);background=modernClick(modernBg,8);isFocusable=true
                contentDescription=g;setOnClickListener{if(!collapsed.add(g))collapsed.remove(g);drawGrid()}
            }
            header.addView(if(closed)txt("›",19f,MUTED).apply{gravity=Gravity.CENTER}else chevron(18,true,MUTED),LayoutParams(d(18),-1))
            header.addView(txt(g,13.5f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(d(6),0,d(5),0)},LayoutParams(0,-1,1f))
            header.addView(txt("${items.size}",12f,MUTED),LayoutParams(-2,-1))
            groupList.addView(header,LayoutParams(-1,d(38)).apply{topMargin=d(3)})
            if(!closed&&presentation.mode==HomePresentation.Mode.LIST){items.forEach{addModernListItem(it,width)}}
            else if(!closed){items.chunked(columns).forEach{chunk->
                val r=row()
                chunk.forEach{v->
                    val selectedNow=v.id==selected
                    val card=column().apply{
                        gravity=Gravity.CENTER_HORIZONTAL;setPadding(d(4),d(9),d(4),d(7));background=modernClick(if(selectedNow)modernSelected else nextOptions?.cardColor?:Color.TRANSPARENT,if(nova)16 else if(next)5 else 0,edge=if(next&&selectedNow)nextAccent else if(selectedNow)modernSelected else nextOptions?.cardColor?:Color.TRANSPARENT)
                        contentDescription=v.title;isSelected=selectedNow;isFocusable=true
                        setOnClickListener{listener.select(v.id)};setOnLongClickListener{listener.contextEdit(v.id);true}
                    };cards[v.id]=card
                    val box=FrameLayout(context)
                    val coverView=ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
                    val rich=next && nextOptions!!.covers && !nextOptions.compact
                    box.addView(coverView,FrameLayout.LayoutParams(if(rich)-1 else d(48),if(rich)-1 else d(48),Gravity.CENTER))
                    if(rich||nova){coverView.setPadding(0,0,0,0);coverTarget(coverView,v)}
                    if(v.favorite)box.addView(txt("★",16f,0xFFFFC857.toInt(),true).apply{gravity=Gravity.CENTER},FrameLayout.LayoutParams(d(22),d(22),Gravity.TOP or Gravity.END))
                    card.addView(box,LayoutParams(-1,d(if(rich)76 else 51)))
                    card.addView(txt(v.title,13f,TEXT,true).apply{gravity=Gravity.CENTER;maxLines=2;ellipsize=TextUtils.TruncateAt.END},LayoutParams(-1,0,1f))
                    card.addView(txt(v.status,10.5f,MUTED).apply{gravity=Gravity.CENTER;maxLines=1;ellipsize=TextUtils.TruncateAt.END},LayoutParams(-1,d(18)))
                    r.addView(card,LayoutParams(0,d(if(rich)134 else 108),1f).apply{setMargins(d(3),d(3),d(3),d(3))})
                }
                repeat(columns-chunk.size){r.addView(View(context),LayoutParams(0,d(if(next&&nextOptions!!.covers&&!nextOptions.compact)134 else 108),1f).apply{setMargins(d(3),d(3),d(3),d(3))})}
                groupList.addView(r,LayoutParams(-1,-2))
            }}
        }
        if(filtered.isEmpty()){
            val empty=column().apply{gravity=Gravity.CENTER;setPadding(d(13),d(22),d(13),d(22));background=solid(Color.TRANSPARENT)}

            val message=if(instances.isEmpty())strings.empty else if(presentation.favoritesOnly)tr("No favorite instances match","Нет избранных сборок по запросу")else tr("No matching instances","Сборки не найдены")
            empty.addView(txt(message,14f,MUTED).apply{gravity=Gravity.CENTER;setPadding(0,d(9),0,d(12));maxLines=3})
            val label=if(instances.isEmpty())strings.add else tr("Clear filters","Сбросить фильтры")
            empty.addView(txt(label,13f,modernInk,true).apply{gravity=Gravity.CENTER;background=modernClick(nextAccent,12);setPadding(d(14),0,d(14),0);minimumHeight=d(48);isFocusable=true;contentDescription=label;setOnClickListener{if(instances.isEmpty())listener.action("add")else{hideSearch();listener.action("clear_filters")}}},LayoutParams(-2,-2))
            groupList.addView(empty,LayoutParams(-1,-2).apply{setMargins(d(3),d(10),d(3),0)})
        }
        gridScroll.post{gridScroll.scrollTo(0,currentY);scheduleCoverLoad()}
        if(nova&&presentation.mode==HomePresentation.Mode.GRID)drawNovaDetail(instances.find{it.id==selected})
    }

    private fun addModernListItem(v:Instance,width:Int){
        val selectedNow=v.id==selected
        val line=row().apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(d(9),d(6),d(5),d(6));background=if(nova)novaUi.novaSelection(selectedNow,DesktopUi.NOVA_ROW,true)else modernClick(if(selectedNow)modernSelected else nextOptions?.cardColor?:Color.TRANSPARENT,0)
            contentDescription=v.title;isSelected=selectedNow;isFocusable=true
            setOnClickListener{listener.select(v.id)};setOnLongClickListener{listener.contextEdit(v.id);true}
        };cards[v.id]=line
        val rich=next&&nextOptions!!.covers&&!nextOptions.compact
        line.addView(FrameLayout(context).apply{
            background=if(nova)novaUi.modernBox(DesktopUi.NOVA_BG,8,DesktopUi.NOVA_EDGE)else solid(Color.TRANSPARENT)
            val picture=ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
            addView(picture,FrameLayout.LayoutParams(if(rich)-1 else d(if(nova)34 else 37),if(rich)-1 else d(if(nova)34 else 37),Gravity.CENTER))
            if(rich||nova)coverTarget(picture,v)
        },LayoutParams(d(if(rich)76 else 45),d(if(rich)45 else 42)))
        val details=column().apply{setPadding(d(10),0,d(4),0);gravity=Gravity.CENTER_VERTICAL}
        details.addView(txt(v.title,14f,TEXT,nova).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        val subtitle=v.status+(if(v.seconds>0&&width<d(500))" · ${formatTime(v.seconds)}" else "")
        details.addView(txt(subtitle,11.5f,MUTED).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END;setPadding(0,d(2),0,0)})
        line.addView(details,LayoutParams(0,-2,1f))
        if(v.favorite)line.addView(txt(if(nova)"◆" else "★",16f,if(nova)DesktopUi.NOVA_MUTED else 0xFFFFC857.toInt(),true).apply{gravity=Gravity.CENTER},LayoutParams(d(20),-2))
        if(v.seconds>0&&width>=d(500))line.addView(txt(formatTime(v.seconds),11f,MUTED).apply{maxLines=1},LayoutParams(-2,-2).apply{marginEnd=d(8)})
        if(nova){
            if(width>=d(570)){
                val edit=novaUi.button(strings.edit){listener.instanceAction(v.id,"edit")}.apply{isEnabled=!busy;contentDescription=tr("Edit ${v.title}","Редактировать: ${v.title}");novaUi.buttonIcon(this,R.drawable.nova_gear)}
                line.addView(edit,LayoutParams(-2,d(44)).apply{marginEnd=d(5)})
                if(selectedNow)actionAnchors["edit"]=edit
            }
            val play=novaUi.button(if(width<d(340))"▶" else strings.launch,true){listener.instanceAction(v.id,"launch")}.apply{
                isEnabled=!busy;contentDescription=tr("Launch ${v.title}","Играть: ${v.title}");setPadding(d(11),0,d(11),0);minimumWidth=d(48);if(width>=d(340))novaUi.buttonIcon(this,R.drawable.nova_play,true)
            }
            line.addView(play,LayoutParams(-2,d(44)).apply{marginEnd=d(4)})
            if(selectedNow)actionAnchors["launch"]=play
        }
        // Only the actually selected row can directly launch: never launch a stale selected instance after a failed selection.
        if(!nova&&selectedNow&&width>=d(450)){
            val play=txt(strings.launch,12f,if(!busy)modernInk else MUTED,true).apply{
                gravity=Gravity.CENTER;setPadding(d(12),0,d(12),0);background=modernClick(if(!busy)nextAccent else modernElevated,11,!busy)
                contentDescription=tr("Launch ${v.title}","Играть: ${v.title}");isEnabled=!busy;isFocusable=!busy
                if(!busy)setOnClickListener{if(selected==v.id&&!busy)listener.action("launch")}
            }
            line.addView(play,LayoutParams(-2,d(44)).apply{marginStart=d(3);marginEnd=d(3)})
        }
        val actions=txt("⋮",22f,TEXT,true).apply{
            gravity=Gravity.CENTER;contentDescription=tr("Actions for ${v.title}","Действия: ${v.title}");tooltipText=contentDescription
            background=modernClick(Color.TRANSPARENT,0,!busy);isEnabled=!busy;isFocusable=!busy
            if(!busy)setOnClickListener{listener.contextEdit(v.id)}
        }
        line.addView(actions,LayoutParams(d(if(nova)48 else 44),d(if(nova)48 else 44)));if(nova&&selectedNow)actionAnchors["instance_more"]=actions
        groupList.addView(line,LayoutParams(-1,d(if(nova)62 else if(nextOptions?.compact==true)52 else 56)).apply{if(nova)bottomMargin=d(7)});if(!nova)divider(groupList,EDGE)
    }

    private fun addListItem(v:Instance){
        val selectedNow=v.id==selected
        val line=row().apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(d(10),d(5),d(8),d(5))
            background=click(if(selectedNow)Color.rgb(33,66,85) else LABEL)
            contentDescription=v.title;isFocusable=true
        }
        bindClassicInstance(line,v)
        cards[v.id]=line
        line.addView(ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER},LayoutParams(d(38),d(38)))
        val details=column().apply{setPadding(d(9),0,d(6),0)}
        details.addView(txt(v.title,13f,if(selectedNow)TEXT else TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        details.addView(txt(v.status,11f,MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        line.addView(details,LayoutParams(0,-2,1f))
        if(v.favorite)line.addView(txt(if(nova)"◆" else "★",16f,if(nova)DesktopUi.NOVA_MUTED else 0xFFFFC857.toInt(),true),LayoutParams(d(22),-2))
        if(v.seconds>0)line.addView(txt(formatTime(v.seconds),11f,MUTED).apply{maxLines=1},LayoutParams(-2,-2))
        groupList.addView(line,LayoutParams(-1,d(52)).apply{setMargins(d(6),d(1),d(6),d(1))})
    }
    private fun formatTime(value:Long):String {
        val s=value.coerceAtLeast(0)
        return if(s>=3600)tr("${s/3600}h ${(s/60)%60}m","${s/3600}ч ${(s/60)%60}м")
        else if(s>=60)tr("${s/60}m ${s%60}s","${s/60}м ${s%60}с") else tr("${s}s","${s}с")
    }
    private fun drawSide(){sidebarContent.removeAllViews();compactPanel.removeAllViews();if(!nova)actionAnchors.clear();val v=instances.find{it.id==selected};if(nova){drawNovaDetail(v);return};if(modern){drawModernSide(v);return};if(compactHome){drawCompactSide(v);return};val img=ImageView(context).apply{setImageDrawable(duplicate(v?.icon));scaleType=ImageView.ScaleType.FIT_CENTER};sidebarContent.addView(img,LayoutParams(d(80),d(80)).apply{gravity=Gravity.CENTER_HORIZONTAL;topMargin=d(11)});sidebarContent.addView(txt(v?.title?:strings.select,13f).apply{gravity=Gravity.CENTER;maxLines=2;ellipsize=TextUtils.TruncateAt.END},LayoutParams(-1,d(31)).apply{topMargin=d(7);bottomMargin=d(3)});divider(sidebarContent,EDGE)
        sidebarContent.addView(View(context),LayoutParams(-1,d(3)));sideAction(strings.launch,R.drawable.dc_prism_launch,"launch",true,v!=null&&!busy);sideAction(strings.kill,R.drawable.dc_prism_status_bad,"kill",false,false);sidebarContent.addView(View(context),LayoutParams(-1,d(3)));divider(sidebarContent,EDGE);sidebarContent.addView(View(context),LayoutParams(-1,d(2)))
        sideAction(strings.edit,R.drawable.dc_prism_instance_settings,"edit",false,v!=null&&!busy);sideAction(strings.group,R.drawable.dc_prism_tag,"group",false,v!=null&&!busy);sideAction(strings.folder,R.drawable.dc_prism_viewfolder,"folder",false,v!=null);sideAction(strings.export,R.drawable.dc_prism_export,"export",true,v!=null&&!busy);sideAction(strings.copy,R.drawable.dc_prism_copy,"copy",false,v!=null&&!busy);sideAction(strings.delete,R.drawable.dc_prism_delete,"delete",false,v!=null&&!busy);sideAction(strings.shortcut,R.drawable.dc_prism_shortcut,"shortcut",false,v!=null)
    }
    /** Selection toolbar stays visible, with a scrollable strip of the same real instance commands. */
    private fun drawModernSide(v:Instance?){
        val wide=modernContentWidth>=d(500)
        val tray=if(wide)row()else column()
        tray.setPadding(d(7),d(5),d(7),d(5));tray.background=solid(modernSurface)
        val active=v!=null&&!busy
        fun command(label:String,res:Int,id:String,enabled:Boolean,primary:Boolean=false):LinearLayout {
            return row().apply{
                gravity=Gravity.CENTER;setPadding(d(10),0,d(10),0);isEnabled=enabled;isFocusable=enabled
                contentDescription=label;tooltipText=label;alpha=if(enabled)1f else .50f
                background=modernClick(if(primary&&enabled)nextAccent else Color.TRANSPARENT,3,enabled)
                addView(icon(res,19));addView(txt(label,12f,if(primary&&enabled)modernInk else TEXT,primary).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END},LayoutParams(-2,-2).apply{marginStart=d(6)})
                if(enabled)setOnClickListener{listener.action(id)}
                actionAnchors[id]=this
            }
        }
        fun arrow(label:String,id:String):FrameLayout=FrameLayout(context).apply{
            contentDescription=label;tooltipText=label;isEnabled=active;isFocusable=active;alpha=if(active)1f else .5f
            background=modernClick(Color.TRANSPARENT,0,active);addView(chevron(16),FrameLayout.LayoutParams(d(16),-1,Gravity.CENTER));if(active)setOnClickListener{listener.action(id)}
            actionAnchors[id]=this
        }
        val top=row().apply{gravity=Gravity.CENTER_VERTICAL}
        if(v!=null)top.addView(ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO},LayoutParams(d(36),d(36)).apply{marginEnd=d(7)})
        val title=column().apply{gravity=Gravity.CENTER_VERTICAL}
        title.addView(txt(v?.title?:strings.select,13f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        if(v!=null)title.addView(txt(v.status,10.5f,MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        top.addView(title,LayoutParams(0,-2,1f))
        top.addView(command(strings.launch,R.drawable.dc_prism_launch,"launch",active,true),LayoutParams(-2,d(46)).apply{marginStart=d(3)})
        top.addView(arrow(tr("Launch options","Варианты запуска"),"launch_options"),LayoutParams(d(44),d(46)).apply{marginStart=d(4)})
        if(wide)tray.addView(top,LayoutParams(min(d(300),max(d(230),modernContentWidth/2)),d(46)))else tray.addView(top,LayoutParams(-1,d(46)))
        val strip=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=true;isFillViewport=false}
        val actions=row().apply{gravity=Gravity.CENTER_VERTICAL}
        fun add(text:String,res:Int,id:String,enabled:Boolean){actions.addView(command(text,res,id,enabled),LayoutParams(-2,d(46)).apply{marginEnd=d(4)})}
        add(strings.edit,R.drawable.dc_prism_instance_settings,"edit",active)
        add(if(v?.favorite==true)tr("Remove favorite","Убрать из избранного")else tr("Favorite","В избранное"),R.drawable.dc_prism_status_good,"favorite",active)
        add(strings.group,R.drawable.dc_prism_tag,"group",active)
        add(strings.folder,R.drawable.dc_prism_viewfolder,"folder",v!=null)
        add(strings.export,R.drawable.dc_prism_export,"export",active)
        actions.addView(arrow(tr("Export options","Варианты экспорта"),"export_options"),LayoutParams(d(44),d(46)).apply{marginEnd=d(4)})
        add(strings.copy,R.drawable.dc_prism_copy,"copy",active)
        add(strings.delete,R.drawable.dc_prism_delete,"delete",active)
        add(strings.shortcut,R.drawable.dc_prism_shortcut,"shortcut",v!=null)
        add(strings.kill,R.drawable.dc_prism_status_bad,"kill",false)
        strip.addView(actions,FrameLayout.LayoutParams(-2,-2))
        if(wide)tray.addView(strip,LayoutParams(0,d(49),1f).apply{marginStart=d(8)})else tray.addView(strip,LayoutParams(-1,d(49)).apply{topMargin=d(5)})
        compactPanel.addView(tray,LayoutParams(-1,-2).apply{setMargins(d(10),d(3),d(10),0)})
    }

    /** In portrait the instance grid gets the full width; desktop actions move into a touchable horizontal strip. */
    private fun drawCompactSide(v:Instance?){
        divider(compactPanel,EDGE)
        val top=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(8),d(4),d(8),d(4))}
        if(v!=null)top.addView(ImageView(context).apply{setImageDrawable(duplicate(v.icon));scaleType=ImageView.ScaleType.FIT_CENTER},LayoutParams(d(38),d(38)).apply{marginEnd=d(8)})
        val title=column().apply{gravity=Gravity.CENTER_VERTICAL}
        title.addView(txt(v?.title?:strings.select,13f,TEXT,true).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        if(v!=null)title.addView(txt(v.status,10.5f,MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END})
        top.addView(title,LayoutParams(0,-2,1f))
        val active=v!=null&&!busy
        fun make(text:String,res:Int,id:String,enabled:Boolean,primary:Boolean=false):LinearLayout{
            return row().apply{
                gravity=Gravity.CENTER;setPadding(d(7),0,d(7),0);isEnabled=enabled;isFocusable=enabled
                contentDescription=text;tooltipText=text;alpha=if(enabled)1f else .50f
                background=click(if(primary)Color.rgb(33,66,85) else LABEL,enabled)
                addView(icon(res,19))
                addView(txt(text,12f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END},LayoutParams(-2,-2).apply{marginStart=d(5)})
                if(enabled)setOnClickListener{listener.action(id)}
                actionAnchors[id]=this
            }
        }
        val play=make(strings.launch,R.drawable.dc_prism_launch,"launch",active,true)
        top.addView(play,LayoutParams(-2,d(44)).apply{marginStart=d(5)})
        val launchDrop=FrameLayout(context).apply{
            isEnabled=active;isFocusable=active;contentDescription=tr("Launch options","Варианты запуска")
            background=click(if(active)Color.rgb(33,66,85)else LABEL,active)
            addView(chevron(16),FrameLayout.LayoutParams(d(16),-1,Gravity.CENTER))
            if(active)setOnClickListener{listener.action("launch_options")}
        }
        top.addView(launchDrop,LayoutParams(d(36),d(44)).apply{marginStart=d(2)})
        actionAnchors["launch_options"]=launchDrop
        compactPanel.addView(top,LayoutParams(-1,-2))
        val strip=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=true;isFillViewport=false}
        val row=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(6),0,d(6),d(3))}
        fun add(text:String,res:Int,id:String,enabled:Boolean){
            row.addView(make(text,res,id,enabled),LayoutParams(-2,d(44)).apply{marginEnd=d(4)})
        }
        add(strings.edit,R.drawable.dc_prism_instance_settings,"edit",active)
        add(strings.group,R.drawable.dc_prism_tag,"group",active)
        add(strings.folder,R.drawable.dc_prism_viewfolder,"folder",v!=null)
        add(strings.export,R.drawable.dc_prism_export,"export_options",active)
        add(strings.copy,R.drawable.dc_prism_copy,"copy",active)
        add(strings.delete,R.drawable.dc_prism_delete,"delete",active)
        add(strings.shortcut,R.drawable.dc_prism_shortcut,"shortcut",v!=null)
        strip.addView(row,FrameLayout.LayoutParams(-2,-2))
        compactPanel.addView(strip,LayoutParams(-1,-2))
    }
    private fun sideAction(label:String,res:Int,id:String,dropdown:Boolean,enabled:Boolean){
        val b=row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(d(8),0,d(2),0);background=DesktopInput.states(this,PANEL);isEnabled=enabled;isFocusable=enabled;contentDescription=label;tooltipText=listOf(label,DesktopInput.hint(id)).filter{it.isNotBlank()}.joinToString("  ");if(enabled)DesktopInput.pointer(this);if(enabled)setOnClickListener{listener.action(id)}}
        b.addView(icon(res,16).apply{if(!enabled){colorFilter=android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply{setSaturation(0f)});alpha=.65f}})
        val field=txt(label,12.5f,if(enabled)TEXT else Color.GRAY).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END}
        val available=(sidebarScroll.layoutParams?.width?:d(140))-d(12+8+2+16+5+(if(dropdown)25 else 0))
        val wrap=field.paint.measureText(label)>available
        b.addView(field,LayoutParams(0,-1,1f).apply{leftMargin=d(5)})
        if(dropdown){
            val arrow=FrameLayout(context).apply{
                contentDescription=if(id=="launch")tr("Launch options","Варианты запуска")else tr("Export options","Варианты экспорта")
                isEnabled=enabled;isFocusable=enabled
                if(enabled){background=click(PANEL);setOnClickListener{listener.action(id+"_options")}}
                addView(chevron(16,false,if(enabled)TEXT else Color.GRAY),FrameLayout.LayoutParams(-1,-1))
            }
            b.addView(arrow,LayoutParams(d(25),-1))
            actionAnchors[id+"_options"]=arrow
        }
        actionAnchors[id]=b
        sidebarContent.addView(b,LayoutParams(-1,d(if(wrap)37 else 29)))
    }
    private fun updateStatus(){status.text=if(busy)tr("Task in progress…","Операция выполняется…")else if(!modern){val count=HomePresentation.filtered(instances,presentation,query).size;val details=instances.find{it.id==selected}?.status.orEmpty();listOf(tr("$count instances","Сборок: $count"),details).filter{it.isNotBlank()}.joinToString("  |  ")}else instances.find{it.id==selected}?.status.orEmpty();val item=instances.find{it.id==selected};val value=formatTime(totalSeconds);timeText.text=if(item!=null&&item.seconds>0)tr("Instance: ${formatTime(item.seconds)} · Total: $value","Сборка: ${formatTime(item.seconds)} · Всего: $value")else "${strings.playtime}: $value"}
}
