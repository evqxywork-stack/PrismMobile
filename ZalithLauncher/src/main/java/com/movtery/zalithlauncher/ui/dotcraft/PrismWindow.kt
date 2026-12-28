package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import com.movtery.zalithlauncher.R
import kotlin.math.roundToInt

/** Native, reusable Qt-style launcher window. All content is real Android controls; no screenshot backgrounds. */
class PrismWindow(val ctx:Context,caption:String,showNav:Boolean=true,showActions:Boolean=false,private val close:()->Unit):LinearLayout(ctx){
    val ui=DesktopUi(ctx)
    val navigation=ui.col()
    val content=ui.col()
    val actions=ui.col()
    val footer=ui.row()
    private val panes=ui.row()
    private val center=ui.col()
    private val leftScroll=ScrollView(ctx)
    private val rightScroll=ScrollView(ctx)
    private val compactActions=HorizontalScrollView(ctx).apply{
        isHorizontalScrollBarEnabled=true;isFillViewport=false
        setBackgroundColor(if(ui.modern)ui.surface else DesktopUi.PANEL);visibility=GONE
    }
    private var actionsHorizontal=false
    private var wideActionPadding=intArrayOf(0,0,0,0)
    private val wideActionParams=java.util.WeakHashMap<View,LayoutParams>()
    private val footerScroll=HorizontalScrollView(ctx).apply{isFillViewport=true;isHorizontalScrollBarEnabled=false}

    private val heading=ui.row()
    private val title=ui.text("",if(ui.modern)18 else 15,DesktopUi.TEXT,true)
    private val pageIcon=ImageView(ctx)
    private val tool=ui.row()
    private val bodyScroll=ScrollView(ctx)
    private val tableArea=FrameLayout(ctx)
    private var installedHeader:View?=null
    var navRatio=if(showActions) .15f else .19f
    var actionsRatio=.15f
    var helpAtRight=!showActions
    var footerPaddingRight=7
    private var categorySelector:Button?=null
    private var settingsNav=false
    private var workspaceRail:NovaWorkspaceNav.Rail?=null
    private var workspaceTabs:HorizontalScrollView?=null
    private var workspaceMenu:Button?=null
    private var workspaceRoute=""
    private var workspaceAction:((String)->Unit)?=null
    private lateinit var footerRule:View
    private var navEnabled=showNav
    private var actsEnabled=showActions
    init {
        orientation=VERTICAL;setBackgroundColor(if(ui.modern)ui.canvas else DesktopUi.WINDOW)
        val bar=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(if(ui.modern)ui.surface else DesktopUi.TOOL);setPadding(ui.dp(if(ui.modern)14 else 10),0,ui.dp(5),0)}
        if(ui.nova){
            bar.addView(ui.button("‹"){close()}.apply{contentDescription=ui.tr("Close window","Закрыть окно");textSize=24f;setPadding(0,0,0,0)},LayoutParams(ui.dp(42),ui.dp(42)).apply{marginEnd=ui.dp(6)})
        }else bar.addView(ImageView(ctx).apply{setImageResource(R.drawable.prism_mobile_mark);scaleType=ImageView.ScaleType.FIT_CENTER},LayoutParams(ui.dp(18),ui.dp(18)))
        bar.addView(ui.text(if(ui.nova)caption.removeSuffix(" — Prism Mobile")else caption,if(ui.nova)16 else if(ui.modern)14 else 13,DesktopUi.TEXT,ui.modern).apply{gravity=if(ui.modern)Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER;if(ui.modern)setPadding(ui.dp(8),0,0,0);maxLines=1;ellipsize=TextUtils.TruncateAt.END},LayoutParams(0,-1,1f))
        val x=ui.text("×",19).apply{gravity=Gravity.CENTER;contentDescription=ui.tr("Close window","Закрыть окно");isFocusable=true;tooltipText=contentDescription;DesktopInput.pointer(this);if(!ui.modern)background=DesktopInput.states(this,DesktopUi.TOOL);setOnClickListener{close()}}
        if(!ui.nova)bar.addView(x,LayoutParams(ui.dp(if(ui.modern)48 else 40),-1));addView(bar,LayoutParams(-1,ui.dp(if(ui.nova)48 else if(ui.modern&&ctx.resources.configuration.screenHeightDp>=420)42 else 36)))
        addView(View(ctx).apply{setBackgroundColor(if(ui.nova)ui.canvas else DesktopUi.EDGE)},LayoutParams(-1,ui.dp(1)))
        addView(tool,LayoutParams(-1,-2));tool.visibility=GONE
        panes.setPadding(0,0,0,0);addView(panes,LayoutParams(-1,0,1f))
        leftScroll.apply{setBackgroundColor(if(ui.modern)ui.surface else DesktopUi.TABLE);isFillViewport=true;isVerticalScrollBarEnabled=false;addView(navigation,FrameLayout.LayoutParams(-1,-2));visibility=if(showNav)VISIBLE else GONE}
        panes.addView(leftScroll,LayoutParams(ui.dp(142),-1))
        if(ui.modern)navigation.setPadding(ui.dp(if(ui.nova)9 else 5),ui.dp(7),ui.dp(if(ui.nova)9 else 5),ui.dp(7));center.setPadding(ui.dp(if(ui.modern)14 else 12),0,ui.dp(if(ui.modern)14 else 10),0);panes.addView(center,LayoutParams(0,-1,1f))
        heading.gravity=Gravity.CENTER_VERTICAL
        if(ui.compact&&!ui.modern){heading.addView(title,LayoutParams(0,-1,1f));heading.addView(pageIcon,LayoutParams(ui.dp(24),ui.dp(24)).apply{marginStart=ui.dp(8)})}else{heading.addView(pageIcon,LayoutParams(ui.dp(26),ui.dp(26)).apply{marginEnd=ui.dp(8)});heading.addView(title,LayoutParams(0,-1,1f))};title.maxLines=2;title.ellipsize=TextUtils.TruncateAt.END
        center.addView(heading,LayoutParams(-1,ui.dp(if(ui.compact)38 else 44)));title.setPadding(0,0,0,0)
        center.addView(tableArea,LayoutParams(-1,0,1f))
        bodyScroll.isFillViewport=true;if(android.os.Build.VERSION.SDK_INT>=29){bodyScroll.verticalScrollbarThumbDrawable=ui.box(Color.rgb(85,89,93),Color.rgb(95,99,102))};bodyScroll.addView(content,FrameLayout.LayoutParams(-1,-2));tableArea.addView(bodyScroll,FrameLayout.LayoutParams(-1,-1))
        rightScroll.apply{if(ui.modern)setBackgroundColor(ui.surface);isFillViewport=true;isVerticalScrollBarEnabled=false;addView(actions,FrameLayout.LayoutParams(-1,-2));visibility=if(showActions)VISIBLE else GONE}
        panes.addView(rightScroll,LayoutParams(ui.dp(145),-1))
        addView(compactActions,LayoutParams(-1,ui.dp(57)))
        footer.gravity=Gravity.CENTER_VERTICAL;footer.setPadding(ui.dp(7),ui.dp(3),ui.dp(7),ui.dp(3));footer.setBackgroundColor(if(ui.nova)ui.canvas else if(ui.modern)ui.surface else DesktopUi.TOOL)
        footerRule=View(ctx).apply{setBackgroundColor(DesktopUi.EDGE)}
        addView(footerRule,LayoutParams(-1,ui.dp(1)))
        footerScroll.setBackgroundColor(if(ui.modern)ui.surface else DesktopUi.TOOL)
        footerScroll.addView(footer,FrameLayout.LayoutParams(-2,-1))
        addView(footerScroll,LayoutParams(-1,ui.dp(if(ui.modern&&ctx.resources.configuration.screenHeightDp>=420)54 else 48)))
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        if(!ui.modern&&event.action==KeyEvent.ACTION_DOWN&&event.repeatCount==0&&event.keyCode==KeyEvent.KEYCODE_ESCAPE&&event.hasNoModifiers()&&findFocus() !is EditText){
            close();return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun onAttachedToWindow(){
        super.onAttachedToWindow()
        if(ui.next&&PrismNextPreferences.get(ctx).motion&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            alpha=0f;animate().alpha(1f).setDuration(150).start()
        }
    }
    override fun onDetachedFromWindow(){if(ui.next){animate().cancel();alpha=1f};super.onDetachedFromWindow()}
    fun inset(left:Int,right:Int,centerLeft:Int,centerRight:Int,height:Int=36){panes.setPadding(ui.dp(left),0,ui.dp(right),0);center.setPadding(ui.dp(centerLeft),0,ui.dp(centerRight),0);heading.layoutParams=LayoutParams(-1,ui.dp(if(ui.compact)maxOf(38,height-6)else maxOf(44,height)))}
    fun heading(name:String,icon:Int=0){title.text=name;if(icon!=0)pageIcon.setImageResource(ui.iconRes(icon))else pageIcon.setImageDrawable(null);pageIcon.visibility=if(icon==0||workspaceRail!=null)GONE else VISIBLE}
    /** Settings have many categories: names remain visible on narrow phones via a chooser. */
    /** Main destinations share the same rail; local categories become a short tab strip,
     * not a second sidebar. Keep the existing body/scroll and real fragment callbacks. */
    fun workspace(route:String,action:(String)->Unit){
        if(!ui.nova||workspaceRail!=null)return
        workspaceRoute=route;workspaceAction=action
        getChildAt(0).visibility=GONE;getChildAt(1).visibility=GONE
        leftScroll.removeView(navigation);leftScroll.visibility=GONE
        val rail=NovaWorkspaceNav.Rail(ctx,route,action);workspaceRail=rail
        panes.addView(rail,0,LayoutParams(ui.dp(172),-1))
        navigation.orientation=HORIZONTAL;navigation.setPadding(0,0,0,0)
        val strip=HorizontalScrollView(ctx).apply{
            isHorizontalScrollBarEnabled=false;isFillViewport=false
            addView(navigation,FrameLayout.LayoutParams(-2,-2))
        };workspaceTabs=strip;center.addView(strip,1,LayoutParams(-1,-2).apply{bottomMargin=ui.dp(5)})
        val menuButton=ui.button("≡"){}.apply{contentDescription=ui.tr("Navigation","Навигация");setPadding(0,0,0,0);visibility=GONE}
        menuButton.setOnClickListener{NovaWorkspaceNav.menu(menuButton,workspaceRoute){action(it)}}
        workspaceMenu=menuButton;heading.addView(menuButton,0,LayoutParams(ui.dp(44),ui.dp(44)).apply{marginEnd=ui.dp(5)})
        val account=ui.button(NovaWorkspaceNav.accountLabel(ui)){action("accounts")}.apply{contentDescription=ui.tr("Accounts","Аккаунты");maxLines=1;ellipsize=TextUtils.TruncateAt.END;maxWidth=ui.dp(118)}
        heading.addView(account,LayoutParams(-2,ui.dp(44)).apply{marginStart=ui.dp(8)})
        title.textSize=20f;pageIcon.visibility=GONE
        heading.layoutParams=LayoutParams(-1,ui.dp(52))
        ui.buttonIcon(account,R.drawable.nova_person)
        if(android.os.Build.VERSION.SDK_INT>=29){
            bodyScroll.verticalScrollbarThumbDrawable=ui.modernBox(DesktopUi.NOVA_EDGE,3)
        }
        hideFooter()
    }
    fun workspaceSelected(route:String){workspaceRoute=route;workspaceRail?.select(route)}
    fun settingsNavigation(){
        settingsNav=true
        categorySelector=ui.button(""){}.apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;visibility=GONE;minimumHeight=ui.dp(40)}
        heading.addView(categorySelector,if(workspaceRail!=null)2 else 1,LayoutParams(0,-2,1f))
    }
    fun categoryMenu(label:String,items:List<PrismMenu.Item>){
        categorySelector?.let{button->
            button.text="$label ▾"
            button.contentDescription=ui.tr("Settings categories","Разделы настроек")
            button.setOnClickListener{PrismMenu.show(button,ui.tr("Settings","Настройки"),items)}
        }
    }
    fun headingAction(label:String,action:()->Unit){
        val b=ui.button(label,false,action).apply{minimumHeight=ui.dp(40);contentDescription=label}
        if(workspaceRail!=null)heading.addView(b,heading.childCount-1,LayoutParams(-2,-2).apply{marginStart=ui.dp(8)})else heading.addView(b,LayoutParams(-2,-2).apply{marginStart=ui.dp(8)})
    }
    fun hideFooter(){footerRule.visibility=GONE;footerScroll.visibility=GONE}
    fun installHeader(view:View?){
        installedHeader?.let{center.removeView(it)};installedHeader=null
        if(view!=null){
            (view.parent as? ViewGroup)?.removeView(view)
            val strip=if(view is LinearLayout&&view.orientation==HORIZONTAL)HorizontalScrollView(ctx).apply{isHorizontalScrollBarEnabled=false;isFillViewport=true;addView(view,FrameLayout.LayoutParams(-2,-2))}else view
            installedHeader=strip
            center.addView(strip,center.indexOfChild(tableArea),LayoutParams(-1,-2).apply{bottomMargin=ui.dp(if(ui.compact)1 else 5)})
        }
    }
    fun toolbarRule(){addView(View(ctx).apply{setBackgroundColor(DesktopUi.MUTED)},3,LayoutParams(-1,ui.dp(1)).apply{leftMargin=ui.dp(11);rightMargin=ui.dp(11)})}
    fun toolbar():LinearLayout{tool.visibility=VISIBLE;tool.setPadding(ui.dp(8),ui.dp(4),ui.dp(8),ui.dp(5));return tool}
    fun useView(view:View){tableArea.removeAllViews();tableArea.addView(view,FrameLayout.LayoutParams(-1,-1))}
    fun settingsBody(fill:Int=DesktopUi.SETTINGS){
        bodyScroll.background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,0)else ui.box(fill,DesktopUi.EDGE,1);ui.groupFill=if(ui.modern)ui.surface else fill
        content.setPadding(ui.dp(if(ui.compact)5 else 8),ui.dp(3),ui.dp(if(ui.compact)5 else 8),ui.dp(12))
        bodyScroll.scrollBarSize=ui.dp(4);bodyScroll.scrollBarStyle=View.SCROLLBARS_INSIDE_OVERLAY
        bodyScroll.isScrollbarFadingEnabled=true
    }
    fun settingsViewport(inset:Boolean){
        bodyScroll.layoutParams=FrameLayout.LayoutParams(-1,-1)
        tableArea.background=null
        settingsBody()
    }
    fun tableBody(){bodyScroll.background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,0)else ui.box(DesktopUi.TABLE,DesktopUi.EDGE);content.setPadding(0,0,0,0)}
    fun scrollBody(){tableArea.removeAllViews();(bodyScroll.parent as? ViewGroup)?.removeView(bodyScroll);tableArea.addView(bodyScroll,FrameLayout.LayoutParams(-1,-1))}
    fun nav(label:String,icon:Int,selected:Boolean,enabled:Boolean=true,onClick:()->Unit){
        if(workspaceRail!=null){
            val tab=ui.tab(label,selected,onClick).apply{contentDescription=label;isEnabled=enabled;maxLines=1;minimumHeight=ui.dp(44)}
            navigation.addView(tab,LayoutParams(-2,ui.dp(40)).apply{marginEnd=ui.dp(4)})
            if(selected)tab.post{if(tab.isAttachedToWindow)workspaceTabs?.smoothScrollTo(tab.left.coerceAtLeast(0),0)}
            return
        }
        val row=ui.row().apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(7),ui.dp(4),ui.dp(6),ui.dp(4))
            background=if(ui.modern) ui.flatRow(selected) else DesktopInput.states(this,if(selected)DesktopUi.SELECT else DesktopUi.TABLE)
            isClickable=enabled;isEnabled=enabled;isSelected=selected;isFocusable=enabled;contentDescription=label;tooltipText=label;if(enabled)DesktopInput.pointer(this)
            if(enabled)setOnClickListener{onClick()}
        }
        if(icon!=0)row.addView(ImageView(ctx).apply{setImageResource(ui.iconRes(icon));scaleType=ImageView.ScaleType.FIT_CENTER;alpha=if(enabled)1f else .45f},LayoutParams(ui.dp(22),ui.dp(22)))
        val t=ui.text(label,13,if(enabled)DesktopUi.TEXT else DesktopUi.MUTED,selected).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END;setPadding(ui.dp(7),0,0,0)}
        row.addView(t,LayoutParams(0,-2,1f))
        row.minimumHeight=ui.dp(if(ui.nova)46 else if(ui.modern)44 else if(ui.compact)38 else 40)
        navigation.addView(row,LayoutParams(-1,-2).apply{setMargins(ui.dp(if(ui.modern)1 else if(ui.compact)0 else 4),ui.dp(if(ui.nova)3 else if(ui.modern)0 else if(ui.compact)0 else 2),ui.dp(if(ui.modern)1 else if(ui.compact)0 else 4),0)})
    }
    fun action(label:String,enabled:Boolean=true,click:()->Unit){
        val b=ui.button(label,false,click).apply{
            isEnabled=enabled;alpha=if(enabled)1f else .55f;gravity=Gravity.CENTER
            minimumHeight=ui.dp(if(PrismLayoutDensity.get(ctx)==PrismLayoutDensity.Mode.DESKTOP && ui.compact)40 else 44);maxLines=3;contentDescription=label
        }
        actions.addView(b,LayoutParams(-1,-2).apply{setMargins(ui.dp(4),ui.dp(3),ui.dp(4),0)})
    }
    fun bottom(help:()->Unit,buttons:List<Pair<String,()->Unit>>){footer.removeAllViews();footer.setPadding(ui.dp(7),ui.dp(3),ui.dp(footerPaddingRight),ui.dp(3))
        fun add(t:String,cb:()->Unit,margin:Int=6,primary:Boolean=false){val b=ui.button(t,primary,cb).apply{gravity=Gravity.CENTER;minimumWidth=ui.dp(64);minWidth=ui.dp(64)};footer.addView(b,LayoutParams(-2,ui.dp(if(ui.modern&&ctx.resources.configuration.screenHeightDp>=420)44 else 38)).apply{marginStart=ui.dp(margin)})}
        if(!helpAtRight)add(ui.tr("Help","Справка"),help,0)
        footer.addView(View(ctx),LayoutParams(0,1,1f))
        buttons.forEachIndexed{i,(t,cb)->add(t,cb,primary=i==0)};if(helpAtRight)add(ui.tr("Help","Справка"),help)
    }
    fun actionVisibility(show:Boolean){actsEnabled=show;rightScroll.visibility=if(show&&!actionsHorizontal)VISIBLE else GONE;compactActions.visibility=if(show&&actionsHorizontal)VISIBLE else GONE;requestLayout()}
    private fun adaptActions(horizontal:Boolean){
        if(actionsHorizontal!=horizontal){
            (actions.parent as? ViewGroup)?.removeView(actions)
            actionsHorizontal=horizontal
            if(horizontal){
                wideActionPadding=intArrayOf(actions.paddingLeft,actions.paddingTop,actions.paddingRight,actions.paddingBottom)
                actions.orientation=HORIZONTAL;actions.gravity=Gravity.CENTER_VERTICAL;actions.setPadding(ui.dp(4),ui.dp(3),ui.dp(4),ui.dp(3))
                compactActions.addView(actions,FrameLayout.LayoutParams(-2,-1))
            }else{
                actions.orientation=VERTICAL;actions.gravity=Gravity.TOP
                actions.setPadding(wideActionPadding[0],wideActionPadding[1],wideActionPadding[2],wideActionPadding[3])
                rightScroll.addView(actions,FrameLayout.LayoutParams(-1,-2))
                for(i in 0 until actions.childCount){
                    val child=actions.getChildAt(i)
                    wideActionParams.remove(child)?.let{child.layoutParams=it}
                }
            }
        }
        if(horizontal){
            for(i in 0 until actions.childCount){
                val child=actions.getChildAt(i)
                if(wideActionParams.containsKey(child))continue
                val original=child.layoutParams as? LayoutParams ?: LayoutParams(-1,-2)
                wideActionParams[child]=LayoutParams(original)
                val width=when(child){
                    is Button->ui.dp(150)
                    is TextView->ui.dp(148)
                    is ViewGroup->ui.dp(180)
                    is ImageView->ui.dp(44)
                    else->if(original.height in 0..ui.dp(3))ui.dp(1)else ui.dp(72)
                }
                val height=if(child is TextView||child is ViewGroup)ui.dp(44)else ui.dp(32)
                child.layoutParams=LayoutParams(width,height).apply{setMargins(ui.dp(3),0,ui.dp(3),0)}
            }
        }
        compactActions.visibility=if(horizontal&&actsEnabled)VISIBLE else GONE
        rightScroll.visibility=if(!horizontal&&actsEnabled)VISIBLE else GONE
    }
    fun navVisibility(show:Boolean){navEnabled=show;leftScroll.visibility=if(show)VISIBLE else GONE}
    override fun onMeasure(wSpec:Int,hSpec:Int){
        val w=View.MeasureSpec.getSize(wSpec)
        if(w>0){
            val compact=w<ui.dp(if(actsEnabled)530 else 430)
            if(workspaceRail!=null){
                val narrow=w<ui.dp(590)
                val railOnly=!narrow&&w<ui.dp(710)
                workspaceRail?.let{it.visibility=if(narrow)GONE else VISIBLE;it.layoutParams.width=ui.dp(if(railOnly)55 else 172);it.compact(railOnly)}
                workspaceMenu?.visibility=if(narrow)VISIBLE else GONE
                leftScroll.visibility=GONE
                workspaceTabs?.visibility=if(narrow&&settingsNav)GONE else VISIBLE
                categorySelector?.visibility=if(narrow&&settingsNav)VISIBLE else GONE
                title.visibility=if(narrow&&settingsNav)GONE else VISIBLE
                pageIcon.visibility=GONE
            }else if(settingsNav){
                val menu=w<ui.dp(590)
                leftScroll.visibility=if(menu)GONE else VISIBLE
                categorySelector?.visibility=if(menu)VISIBLE else GONE
                title.visibility=if(menu)GONE else VISIBLE
                pageIcon.visibility=if(menu)GONE else VISIBLE
            }
            if(workspaceRail==null){
            leftScroll.layoutParams.width=if(compact)ui.dp(if(ui.modern)58 else 48) else (w*navRatio).roundToInt().coerceIn(ui.dp(142),ui.dp(210))
            for(i in 0 until navigation.childCount){
                val row=navigation.getChildAt(i) as? LinearLayout ?: continue
                val label=row.getChildAt(row.childCount-1) as? TextView ?: continue
                val visible=if(compact)GONE else VISIBLE
                if(label.visibility!=visible)label.visibility=visible
                row.gravity=if(compact)Gravity.CENTER else Gravity.CENTER_VERTICAL
            }
            }
            adaptActions(w<ui.dp(530)&&actsEnabled)
            rightScroll.layoutParams.width=(w*actionsRatio).roundToInt().coerceIn(ui.dp(108),ui.dp(174))
        }
        super.onMeasure(wSpec,hSpec)
    }
    companion object {
        val INSTANCE_TABS = listOf("minecraftlog" to R.drawable.dc_prism_log,"version" to R.drawable.dc_prism_minecraft,"mods" to R.drawable.dc_prism_loadermods,"resourcepacks" to R.drawable.dc_prism_resourcepacks,"shaderpacks" to R.drawable.dc_prism_shaderpacks,"notes" to R.drawable.dc_prism_notes,"saves" to R.drawable.dc_prism_worlds,"servers" to R.drawable.dc_prism_server,"screenshots" to R.drawable.dc_prism_screenshots,"settings" to R.drawable.dc_prism_instance_settings,"logs" to R.drawable.dc_prism_log)
    }
}

/** Real reusable table with optional selectable rows, filter, alternating colors and adjustable columns. */
class PrismTable(ctx:Context,val columns:List<String>,private val weights:List<Float>,private val selection:(Int)->Unit={}):LinearLayout(ctx){
    data class Row(val cells:List<String>,val checked:Boolean?=null,val icon:Int=0)
    val ui=DesktopUi(ctx)
    private val list=ui.col()
    private val header=ui.row()
    private val filter=ui.edit(ui.tr("Filter…","Фильтр…"))
    private val filterLabel=ui.text(ui.tr("Filter:","Фильтр:"),13)
    private val filterRow=ui.row()
    private var searchTrailing:View?=null
    private var stackedSearch=false
    private var rows:List<Row> = emptyList()
    private var compactList=false
    var selected:Int=-1;private set
    var rowIconSpace:Int=0
    var rowHeight:Int=32
    var emptyMessage:String?=null
    var emptyIcon:Int=0
    fun headerHeight(height:Int){header.layoutParams.height=ui.dp(maxOf(if(ui.modern)32 else if(ui.compact)24 else 30,height))}
    private val scroll=ScrollView(ctx)
    init {
        orientation=VERTICAL
        val frame=ui.col().apply{
            background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,0,DesktopUi.EDGE)else ui.box(DesktopUi.TABLE,DesktopUi.EDGE)
            if(ui.modern)setPadding(0,0,0,0)
        }
        header.setBackgroundColor(if(ui.modern)Color.TRANSPARENT else DesktopUi.SETTINGS_TAB)
        frame.addView(header,LayoutParams(-1,ui.dp(if(ui.modern)32 else if(ui.compact)26 else 30)))
        columns.forEachIndexed{i,s->
            header.addView(ui.text(s,12,if(ui.modern)DesktopUi.MUTED else DesktopUi.TEXT).apply{
                setPadding(ui.dp(if(ui.modern)9 else 7),0,ui.dp(3),0);maxLines=2;ellipsize=TextUtils.TruncateAt.END
            },LayoutParams(0,-1,weights.getOrElse(i){1f}))
        }
        if(ui.modern)frame.addView(View(ctx).apply{setBackgroundColor(DesktopUi.MODERN_ELEVATED)},LayoutParams(-1,ui.dp(1)))
        scroll.isFillViewport=true
        scroll.addView(list,FrameLayout.LayoutParams(-1,-2));frame.addView(scroll,LayoutParams(-1,0,1f))
        filterRow.apply{
            gravity=Gravity.CENTER_VERTICAL
            setPadding(0,ui.dp(if(ui.modern)0 else 6),0,ui.dp(if(ui.modern)5 else 0))
            addView(filterLabel.apply{maxLines=1;setPadding(0,0,ui.dp(5),0)},LayoutParams(-2,ui.dp(29)))
            addView(filter,LayoutParams(0,ui.dp(if(ui.modern)40 else 36),1f))
        }
        if(ui.modern){
            filterLabel.visibility=GONE
            filter.hint=ui.tr("Search","Поиск")
            filter.contentDescription=ui.tr("Search table","Поиск в списке")
            val icon=ctx.getDrawable(R.drawable.ic_search)?.mutate()
            icon?.setTint(DesktopUi.MUTED);icon?.setBounds(0,0,ui.dp(18),ui.dp(18))
            filter.setCompoundDrawablesRelative(icon,null,null,null);filter.compoundDrawablePadding=ui.dp(7)
            addView(filterRow,LayoutParams(-1,-2));addView(frame,LayoutParams(-1,0,1f))
        }else{
            // The Classic dialog keeps its original bottom filter and child order.
            addView(frame,LayoutParams(-1,0,1f));addView(filterRow,LayoutParams(-1,-2))
        }
        filter.doAfterTextChanged{render()}
    }
    fun setRows(value:List<Row>,sel:Int=selected){
        rows=value;selected=sel.coerceIn(-1,value.lastIndex)
        if(rowIconSpace>0&&!ui.modern){
            header.setPadding(0,0,if(value.isEmpty())0 else ui.dp(11),0);scroll.isScrollbarFadingEnabled=false;scroll.scrollBarSize=ui.dp(11);scroll.scrollBarStyle=View.SCROLLBARS_INSIDE_INSET
            val lp=header.getChildAt(0).layoutParams as LayoutParams;lp.weight=if(value.isEmpty())13.5f else weights[0];header.getChildAt(0).layoutParams=lp
        }
        render()
    }
    fun searchOnly(){filterLabel.visibility=GONE;filter.layoutParams.height=ui.dp(if(ui.modern)40 else 36);filter.hint=ui.tr("Search","Поиск")}
    fun setFilterVisible(visible:Boolean){filterRow.visibility=if(visible)VISIBLE else GONE}
    /** Modern picker keeps filtering and refresh beside search on wide screens, below on a phone. */
    fun setSearchTrailing(view:View){
        if(!ui.modern)return
        searchTrailing?.let{filterRow.removeView(it)}
        (view.parent as? ViewGroup)?.removeView(view)
        searchTrailing=view
        filterRow.addView(view,LayoutParams(-2,-2).apply{marginStart=ui.dp(5)})
        requestLayout()
    }
    // Keep the row as the sole touch target. Child tooltips install a long-click
    // listener on TextViews, which consume taps before a parent row can select.
    private val renderedRows = mutableMapOf<Int, View>()
    private fun paintSelection(view: View, index: Int) {
        view.isSelected = index == selected
        if(ui.modern){
            view.background=ui.flatRow(index==selected,if(index%2==0)DesktopUi.MODERN_BG else DesktopUi.MODERN_SURFACE)
        }else view.background=DesktopInput.states(view,if(index==selected)DesktopUi.SELECT else if(index%2==0)DesktopUi.TABLE else DesktopUi.ALT)
    }
    private fun choose(index: Int) {
        val old = selected
        selected = index
        renderedRows[old]?.let { paintSelection(it, old) }
        renderedRows[index]?.let { paintSelection(it, index) }
        // Keep scroll position and row view identity; do not rebuild hundreds of rows on each tap.
        selection(index)
    }
    private fun addMarker(field:LinearLayout,row:Row,modern:Boolean,compact:Boolean){
        if(row.checked!=null){
            field.addView(CheckBox(context).apply{
                isChecked=row.checked;isClickable=false;isLongClickable=false;isFocusable=false
                buttonTintList=android.content.res.ColorStateList.valueOf(ui.accent);scaleX=if(modern).85f else .72f;scaleY=scaleX
            },LayoutParams(ui.dp(if(modern)28 else 24),ui.dp(if(modern)28 else 24)))
        }
        val iconSize=ui.dp(if(modern)22 else 16)
        if(rowIconSpace>0){
            val box=FrameLayout(context)
            if(row.icon!=0)box.addView(ImageView(context).apply{setImageResource(row.icon);scaleType=ImageView.ScaleType.FIT_CENTER},FrameLayout.LayoutParams(iconSize,iconSize,Gravity.CENTER))
            field.addView(box,LayoutParams(ui.dp(if(modern)maxOf(28,rowIconSpace)else rowIconSpace),if(compact)ui.dp(32)else -1))
        }else if(row.icon!=0){
            field.addView(ImageView(context).apply{setImageResource(row.icon);scaleType=ImageView.ScaleType.FIT_CENTER},LayoutParams(iconSize,iconSize).apply{marginEnd=ui.dp(if(modern)6 else 3)})
        }
    }
    private fun cell(text:String,primary:Boolean=false)=ui.text(text,13,if(ui.modern&&!primary)DesktopUi.MUTED else DesktopUi.TEXT).apply{
        maxLines=if(ui.modern)2 else 1;ellipsize=TextUtils.TruncateAt.END
        isClickable=false;isLongClickable=false;isFocusable=false
    }
    private fun render(){
        renderedRows.clear();list.removeAllViews()
        val query=filter.text.toString()
        rows.forEachIndexed{i,row->
            if(query.isNotBlank()&&!row.cells.joinToString(" ").contains(query,true))return@forEachIndexed
            val r=ui.row().apply{
                gravity=Gravity.CENTER_VERTICAL;isFocusable=true
                contentDescription=row.cells.joinToString(" ");tooltipText=contentDescription
                DesktopInput.pointer(this)
                setOnClickListener{choose(i)}
                if(!ui.modern)setOnKeyListener{_,key,event->
                    if(event.action!=KeyEvent.ACTION_DOWN||!event.hasNoModifiers())return@setOnKeyListener false
                    when(key){
                        KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_MOVE_HOME,KeyEvent.KEYCODE_MOVE_END->{
                            val keys=renderedRows.keys.sorted()
                            val pos=keys.indexOf(i)
                            val next=when(key){KeyEvent.KEYCODE_MOVE_HOME->0;KeyEvent.KEYCODE_MOVE_END->keys.lastIndex;KeyEvent.KEYCODE_DPAD_DOWN->(pos+1).coerceAtMost(keys.lastIndex);else->(pos-1).coerceAtLeast(0)}
                            keys.getOrNull(next)?.let{index->choose(index);renderedRows[index]?.requestFocus()}
                            true
                        }
                        KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER->{if(event.repeatCount==0)choose(i);true}
                        else->false
                    }
                }

            }
            paintSelection(r,i);renderedRows[i]=r
            if(ui.modern&&compactList){
                r.setPadding(ui.dp(8),ui.dp(5),ui.dp(8),ui.dp(5))
                addMarker(r,row,true,true)
                val details=ui.col()
                details.addView(cell(row.cells.firstOrNull().orEmpty(),true),LayoutParams(-1,-2))
                val meta=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
                row.cells.drop(1).forEachIndexed{j,value->
                    val label=cell(value).apply{setTextSize(12f)}
                    meta.addView(label,LayoutParams(0,-2,weights.getOrElse(j+1){1f}).apply{marginEnd=ui.dp(4)})
                }
                if(row.cells.size>1)details.addView(meta,LayoutParams(-1,-2).apply{topMargin=ui.dp(2)})
                r.addView(details,LayoutParams(0,-2,1f))
                r.minimumHeight=ui.dp(54)
                list.addView(r,LayoutParams(-1,-2).apply{bottomMargin=ui.dp(2)})
            }else{
                row.cells.forEachIndexed{j,value->
                    val field=ui.row().apply{
                        gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(if(ui.modern)9 else 5),0,ui.dp(3),0)
                    }
                    if(j==0)addMarker(field,row,ui.modern,false)
                    field.addView(cell(value,j==0),LayoutParams(0,-1,1f))
                    r.addView(field,LayoutParams(0,-1,weights.getOrElse(j){1f}))
                }
                val fontScale=context.resources.configuration.fontScale
                val height=if(ui.modern)maxOf(44,rowHeight,(40*fontScale).roundToInt()) else maxOf(if(ui.compact)30 else 36,rowHeight)
                list.addView(r,LayoutParams(-1,ui.dp(height)).apply{if(ui.modern)bottomMargin=0})
            }
        }
        if(list.childCount==0){
            val empty=ui.col().apply{gravity=Gravity.CENTER;setPadding(ui.dp(12),ui.dp(18),ui.dp(12),ui.dp(18))}
            if(ui.modern&&query.isBlank()&&emptyIcon!=0)empty.addView(
                ImageView(context).apply{setImageResource(emptyIcon);scaleType=ImageView.ScaleType.FIT_CENTER;alpha=.85f},
                LayoutParams(ui.dp(36),ui.dp(36)).apply{bottomMargin=ui.dp(7)})
            empty.addView(ui.text(if(query.isBlank())emptyMessage?:ui.tr("No entries","Нет записей")else ui.tr("No matching entries","Ничего не найдено"),13,DesktopUi.MUTED).apply{gravity=Gravity.CENTER},LayoutParams(-1,-2))
            if(query.isNotBlank())empty.addView(ui.button(ui.tr("Clear filter","Сбросить фильтр")){filter.setText("")},LayoutParams(-2,ui.dp(if(ui.modern)44 else 36)).apply{topMargin=ui.dp(6)})
            list.addView(empty,LayoutParams(-1,-2))
        }
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        if(!ui.modern&&filterRow.visibility==VISIBLE&&DesktopInput.command(event,findFocus() is EditText)=="find"){
            filter.requestFocus()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun onMeasure(wSpec:Int,hSpec:Int){
        if(ui.modern){
            val known=View.MeasureSpec.getMode(wSpec)!=View.MeasureSpec.UNSPECIFIED
            val width=View.MeasureSpec.getSize(wSpec)
            val narrow=known&&width<ui.dp(390)
            if(narrow!=compactList){
                compactList=narrow;header.visibility=if(narrow)GONE else VISIBLE;render()
            }
            searchTrailing?.let{trailing->
                val stacked=known&&width<ui.dp(455)
                if(stacked!=stackedSearch){
                    stackedSearch=stacked;filterRow.orientation=if(stacked)VERTICAL else HORIZONTAL
                    filter.layoutParams=if(stacked)LayoutParams(-1,ui.dp(40))else LayoutParams(0,ui.dp(40),1f)
                    trailing.layoutParams=if(stacked)LayoutParams(-1,-2).apply{topMargin=ui.dp(4)}else LayoutParams(-2,-2).apply{marginStart=ui.dp(5)}
                }
            }
        }
        super.onMeasure(wSpec,hSpec)
    }
}
