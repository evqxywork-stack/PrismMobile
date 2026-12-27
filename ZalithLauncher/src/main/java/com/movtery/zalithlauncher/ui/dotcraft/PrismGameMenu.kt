package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.ViewControlMenuBinding
import com.movtery.zalithlauncher.databinding.ViewGameMenuBinding
import java.util.function.Consumer
import kotlin.math.min

/**
 * Reorganizes the REAL game drawer's bound views into six independently
 * scrollable Prism pages. Listeners, selected values, references and conditional
 * visibility remain attached to the original views; no dummy controls.
 */
object PrismGameMenu {
    const val PAGE_COUNT = 6

    @JvmStatic fun drawerWidth(screenWidthDp: Int, landscape: Boolean): Int =
        if (landscape) min(screenWidthDp.coerceAtLeast(1), min(420, (screenWidthDp * .58f).toInt().coerceAtLeast(280)))
        else (screenWidthDp - 24).coerceAtLeast(1).coerceAtMost(420)

    /** The optional modern panel needs room for a left navigation rail; short/narrow windows
     * use touch tabs automatically without changing the existing Classic width. */
    @JvmStatic fun drawerWidth(context:Context,screenWidthDp:Int,landscape:Boolean):Int =
        if(!PrismAppearance.isModern(context))drawerWidth(screenWidthDp,landscape)
        else if(landscape)min(screenWidthDp.coerceAtLeast(1),min(560,(screenWidthDp*.74f).toInt().coerceAtLeast(300)))
        else (screenWidthDp-16).coerceIn(1,screenWidthDp.coerceAtLeast(1)).coerceAtMost(560)

    private fun title(ui: DesktopUi, root: LinearLayout, name: String, close: Runnable) {
        val row=ui.row().apply {
            gravity=Gravity.CENTER_VERTICAL
            background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,12)else ui.box(DesktopUi.HEADER,DesktopUi.EDGE,0)
            setPadding(ui.dp(if(ui.modern)14 else 8),0,ui.dp(if(ui.modern)8 else 4),0)
        }
        row.addView(ImageView(ui.context).apply{setImageResource(ui.iconRes(R.drawable.dc_prism_settings));scaleType=ImageView.ScaleType.CENTER_INSIDE},LinearLayout.LayoutParams(ui.dp(if(ui.modern)26 else 22),ui.dp(30)))
        row.addView(ui.text(name,if(ui.modern)16 else 14,DesktopUi.TEXT,true).apply{setPadding(ui.dp(7),0,0,0)},LinearLayout.LayoutParams(0,-1,1f))
        row.addView(ui.button("×"){close.run()}.apply{
            textSize=19f;contentDescription=ui.tr("Close settings","Закрыть настройки");setPadding(0,0,0,0)
            background=if(ui.modern)ui.commandBox()else ui.clickBox(DesktopUi.HEADER,DesktopUi.EDGE)
        },LinearLayout.LayoutParams(ui.dp(if(ui.modern)48 else 42),ui.dp(if(ui.modern)48 else 38)))
        root.addView(row,LinearLayout.LayoutParams(-1,ui.dp(if(ui.modern)56 else 38)))
    }

    private fun detach(view:View) { (view.parent as? ViewGroup)?.removeView(view) }

    private fun format(ui:DesktopUi,v:View,icons:Map<Int,Int>) {
        when (v) {
            is CheckBox -> {
                v.buttonDrawable=ui.context.getDrawable(R.drawable.dc_qt_check)
                v.buttonTintList=null;v.minimumWidth=ui.dp(36);v.minimumHeight=ui.dp(if(ui.modern)48 else 36)
            }
            is SeekBar -> {
                v.thumbTintList=ColorStateList.valueOf(ui.accent)
                v.progressTintList=ColorStateList.valueOf(ui.accent)
                v.progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.EDGE)
                v.minimumHeight=ui.dp(if(ui.modern)44 else 34)
            }
            is TextView -> {
                v.textSize=13f;v.includeFontPadding=false
                v.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(DesktopUi.MUTED,DesktopUi.TEXT)))
                when {
                    icons.containsKey(v.id) -> {
                        val icon=ui.context.getDrawable(ui.iconRes(icons.getValue(v.id)))?.apply { setBounds(0,0,ui.dp(19),ui.dp(19)) }
                        v.setCompoundDrawablesRelative(icon,null,null,null);v.compoundDrawablePadding=ui.dp(8)
                        v.gravity=Gravity.CENTER_VERTICAL or Gravity.START;v.minimumHeight=ui.dp(if(ui.modern)48 else 38)
                        v.setPadding(ui.dp(if(ui.modern)12 else 9),ui.dp(5),ui.dp(7),ui.dp(5));v.setSingleLine(false);v.maxLines=if(ui.modern)3 else 2
                        if(ui.modern) {
                            val primary=v.id in setOf(R.id.game_record_toggle,R.id.edit_control,R.id.save_and_exit)
                            val destructive=v.id==R.id.force_close||v.id==R.id.exit
                            v.background=if(destructive) android.graphics.drawable.RippleDrawable(
                                ColorStateList.valueOf(0x18FFFFFF),ui.modernBox(DesktopUi.MODERN_SURFACE,10,0xFF925052.toInt()),null)
                                else ui.commandBox(primary)
                            val foreground=if(primary)DesktopUi.MODERN_INK else if(destructive)0xFFF0AAAA.toInt() else DesktopUi.TEXT
                            v.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(DesktopUi.MUTED,foreground)))
                        }else v.background=ui.clickBox(DesktopUi.HEADER,if(v.id==R.id.force_close)0xFF925052.toInt() else DesktopUi.EDGE)
                    }
                    (v.isClickable || ui.modern) && (v.text == "+" || v.text == "-") -> {
                        v.textSize=17f;v.gravity=Gravity.CENTER
                        v.background=if(ui.modern)ui.commandBox()else ui.clickBox(DesktopUi.HEADER,DesktopUi.EDGE)
                        if(ui.modern) {
                            v.layoutParams=v.layoutParams.apply{width=ui.dp(48);height=ui.dp(48)}
                            v.minimumHeight=ui.dp(48)
                        }
                    }
                    v.id==R.id.hotbar_type -> {
                        v.background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE,if(ui.modern)10 else 1)
                        v.minimumHeight=ui.dp(if(ui.modern)48 else 38)
                    }
                }
            }
        }
        if(v is ViewGroup) {
            if(v.isClickable&&v !is android.widget.AdapterView<*>) {
                v.background=ui.clickBox(DesktopUi.TABLE,DesktopUi.EDGE)
                v.setPadding(ui.dp(if(ui.modern)10 else 7),ui.dp(if(ui.modern)6 else 3),ui.dp(if(ui.modern)10 else 7),ui.dp(if(ui.modern)6 else 3))
                v.minimumHeight=ui.dp(if(ui.modern)48 else 40)
            }
            for(i in 0 until v.childCount) format(ui,v.getChildAt(i),icons)
        }
    }

    private fun addExisting(ui:DesktopUi, target:LinearLayout, view:View, icons:Map<Int,Int>) {
        detach(view)
        format(ui,view,icons)
        if(ui.modern && view is LinearLayout && !view.isClickable) {
            view.background=null
            view.setPadding(ui.dp(3),ui.dp(4),ui.dp(3),ui.dp(4))
        }
        target.addView(view,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(if(ui.modern)3 else 5)})
    }

    private fun section(ui:DesktopUi,sectionName:String,icon:Int):LinearLayout = ui.col().apply {
        setPadding(ui.dp(if(ui.modern)12 else 8),ui.dp(if(ui.modern)9 else 6),ui.dp(if(ui.modern)12 else 8),ui.dp(if(ui.modern)12 else 8))
        subsection(ui,this,sectionName,icon)
    }
    private fun subsection(ui:DesktopUi,parent:LinearLayout,label:String,icon:Int){
        val row=ui.row().apply{
            gravity=Gravity.CENTER_VERTICAL;background=null
            setPadding(ui.dp(if(ui.modern)2 else 7),ui.dp(if(ui.modern)9 else 6),ui.dp(6),ui.dp(if(ui.modern)5 else 6))
            val image=ImageView(ui.context).apply{setImageResource(ui.iconRes(icon));scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
            addView(image,LinearLayout.LayoutParams(ui.dp(20),ui.dp(20)).apply{marginEnd=ui.dp(7)})
            addView(ui.text(label,if(ui.modern)15 else 13,DesktopUi.TEXT,ui.modern),LinearLayout.LayoutParams(0,-2,1f))
        }
        parent.addView(row,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(3);bottomMargin=ui.dp(1)})
        ui.rule(parent)
    }

    @JvmStatic fun install(b:ViewGameMenuBinding,close:Runnable,appearanceChanged:Consumer<GameOverlayControl.Appearance>) =
        install(b,close,appearanceChanged,Runnable{})

    @JvmStatic fun install(b:ViewGameMenuBinding,close:Runnable,appearanceChanged:Consumer<GameOverlayControl.Appearance>,monitorChanged:Runnable) = install(b,close,appearanceChanged,monitorChanged,Runnable{})

    @JvmStatic fun install(b:ViewGameMenuBinding,close:Runnable,appearanceChanged:Consumer<GameOverlayControl.Appearance>,monitorChanged:Runnable,monitorMove:Runnable) =
        install(b,close,appearanceChanged,monitorChanged,monitorMove,Runnable{})

    @JvmStatic fun install(b:ViewGameMenuBinding,close:Runnable,appearanceChanged:Consumer<GameOverlayControl.Appearance>,monitorChanged:Runnable,monitorMove:Runnable,benchmark:Runnable) {
        val root=b.root as LinearLayout
        val ui=DesktopUi(root.context)
        // Apply native text/checkbox styling before moving the original bound controls.
        PrismSkin.apply(root)
        val oldScroll=root.getChildAt(1) as ScrollView
        val oldBody=oldScroll.getChildAt(0) as LinearLayout
        val recordingHint=(0 until oldBody.childCount).map{oldBody.getChildAt(it)}
            .filterIsInstance<TextView>().firstOrNull{it.text.toString()==ui.context.getText(R.string.dotcraft_record_info).toString()}
        val icons=mapOf(
            R.id.force_close to R.drawable.dc_prism_status_bad,
            R.id.log_output to R.drawable.dc_prism_log,
            R.id.reload_resources to R.drawable.dc_prism_refresh,
            R.id.send_custom_key to R.drawable.dc_prism_externaltools,
            R.id.game_record_fps to R.drawable.dc_prism_screenshots,
            R.id.game_record_toggle to R.drawable.dc_prism_launch,
            R.id.custom_mouse to R.drawable.dc_prism_settings,
            R.id.replacement_customcontrol to R.drawable.dc_prism_viewfolder,
            R.id.edit_control to R.drawable.dc_prism_instance_settings
        )
        val names=listOf(
            ui.tr("General","Общие"), ui.tr("Video","Видео"), ui.tr("Controls","Управление"),
            ui.tr("Gyro","Гироскоп"),ui.tr("Hotbar","Хотбар"),ui.tr("Overlay","Оверлей")
        )
        val panels=listOf(
            section(ui,ui.tr("Game and diagnostics","Игра и диагностика"),R.drawable.dc_prism_log),
            section(ui,ui.tr("Display","Экран"),R.drawable.dc_prism_minecraft),
            section(ui,ui.tr("Touch controls","Сенсорное управление"),R.drawable.dc_prism_instance_settings),
            section(ui,ui.tr("Gyroscope","Гироскоп"),R.drawable.dc_prism_settings),
            section(ui,ui.tr("Hotbar","Панель быстрого доступа"),R.drawable.dc_prism_loadermods),
            section(ui,ui.tr("In-game monitor and button","Мониторинг и кнопка меню"),R.drawable.dc_prism_settings)
        )
        fun put(page:Int,vararg views:View){for(v in views)addExisting(ui,panels[page],v,icons)}
        if(ui.nova){
            put(0,b.logOutput)
            ui.settingAction(panels[0],ui.tr("FPS benchmark","Тест производительности FPS")){benchmark.run()}
            subsection(ui,panels[0],ui.tr("Troubleshooting","Устранение неполадок"),R.drawable.dc_prism_refresh)
            put(0,b.reloadResources,b.reloadResourcesHint,b.sendCustomKey)
        }else put(0,b.reloadResources,b.reloadResourcesHint,b.logOutput,b.sendCustomKey)
        b.reloadResourcesHint.textSize=12f;b.reloadResourcesHint.setTextColor(DesktopUi.MUTED)
        if(!ui.nova)ui.addButton(panels[0],ui.tr("FPS benchmark","Тест производительности FPS")){benchmark.run()}
        subsection(ui,panels[0],ui.tr("Game session","Игровая сессия"),R.drawable.dc_prism_launch)
        put(0,b.forceClose)
        put(1,b.resolutionScalerLayout)
        subsection(ui,panels[1],ui.tr("Gameplay recording","Запись игры"),R.drawable.dc_prism_screenshots)
        put(1,b.gameRecordFps,b.gameRecordAudio,b.gameRecordToggle)
        recordingHint?.let { put(1,it);it.setTextColor(DesktopUi.MUTED);it.textSize=12f }
        put(2,b.disableGesturesLayout,b.disableDoubleTapLayout,b.timeLongPressTriggerLayout,
            b.mouseSpeedLayout,b.customMouse,b.replacementCustomcontrol,b.editControl)
        com.movtery.zalithlauncher.feature.controls.PrismRadialSettings.add(ui,panels[2])
        put(3,b.enableGyroLayout,b.gyroLayout)
        panels[4].addView(ui.text(ui.context.getString(R.string.option_hotbar_type),13,DesktopUi.MUTED))
        put(4,b.hotbarType,b.hotbarWidthLayout,b.hotbarHeightLayout)
        // Frequently used monitor settings come first; a real jump button avoids scrolling past
        // all monitor controls to reach the floating gear controls (especially on small displays).
        val jumpRow=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        var gearAnchor:View?=null
        fun jump(target:View?){
            var ancestor:View?=panels[5]
            while(ancestor!=null && ancestor !is ScrollView)ancestor=ancestor.parent as? View
            val scroll=ancestor as? ScrollView?:return
            scroll.smoothScrollTo(0,target?.top?:0)
        }
        jumpRow.addView(ui.button(ui.tr("Monitor","Монитор")){jump(null)},LinearLayout.LayoutParams(0,ui.dp(if(ui.modern)48 else 38),1f).apply{marginEnd=ui.dp(3)})
        jumpRow.addView(ui.button(ui.tr("Menu button","Кнопка меню")){jump(gearAnchor)},LinearLayout.LayoutParams(0,ui.dp(if(ui.modern)48 else 38),1f))
        panels[5].addView(jumpRow,LinearLayout.LayoutParams(-1,-2))
        com.movtery.zalithlauncher.feature.monitor.GameMonitorSettings.add(ui,panels[5],monitorChanged,Runnable{close.run();monitorMove.run()})
        subsection(ui,panels[5],ui.tr("Compact counters","Простые счётчики"),R.drawable.dc_prism_log)
        put(5,b.openFpsInfoLayout,b.openMemoryInfoLayout)
        subsection(ui,panels[5],ui.tr("Floating settings button","Плавающая кнопка настроек"),R.drawable.dc_prism_settings)
        gearAnchor=panels[5].getChildAt((panels[5].childCount-2).coerceAtLeast(0))
        GameOverlayControl.add(ui,panels[5],appearanceChanged)
        root.removeAllViews()
        root.orientation=LinearLayout.VERTICAL;root.setPadding(0,0,0,0)
        root.background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,if(ui.nova)22 else 14)else ui.box(DesktopUi.WINDOW,DesktopUi.EDGE,0)
        // Consume blank menu taps rather than leaking to a gameplay surface.
        root.isClickable=true;root.isFocusable=true
        title(ui,root,ui.tr("Game settings","Настройки игры"),close)
        val tabIcons=listOf(R.drawable.dc_prism_settings,R.drawable.dc_prism_screenshots,R.drawable.dc_prism_instance_settings,
            R.drawable.dc_prism_externaltools,R.drawable.dc_prism_loadermods,R.drawable.dc_prism_log)
        val tabs=mutableListOf<Button>()
        val body=FrameLayout(ui.context)
        val scrolls=panels.map{ui.scrolling(it).apply{isFillViewport=true;visibility=View.GONE;isVerticalScrollBarEnabled=true}}
        scrolls.forEach{body.addView(it,FrameLayout.LayoutParams(-1,-1))}
        var selected=0
        fun select(index:Int) {
            if(index!=selected)b.hotbarType.dismiss()
            selected=index
            for(i in scrolls.indices){
                scrolls[i].visibility=if(i==index)View.VISIBLE else View.GONE
                if(i<tabs.size){
                    tabs[i].background=if(ui.modern) {
                        val fill=if(i==index)DesktopUi.MODERN_SELECTED else Color.TRANSPARENT
                        android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x18FFFFFF),
                            ui.modernBox(fill,if(ui.nova)18 else 10,if(i==index&&!ui.nova)ui.accent else fill),null)
                    }else ui.tabBox(i==index)
                    tabs[i].setTextColor(if(i==index)DesktopUi.TEXT else DesktopUi.MUTED)
                    tabs[i].isSelected=i==index
                }
            }
        }
        if(ui.modern) {
            names.forEachIndexed { index,name ->
                val tab=ui.button(name){select(index)}.apply{
                    contentDescription=name
                    gravity=Gravity.CENTER_VERTICAL or Gravity.START
                    maxLines=2
                    minimumHeight=ui.dp(48)
                    textSize=13f
                }
                tabs.add(tab)
            }
            root.addView(ModernGamePager(ui,tabs,tabIcons,body),LinearLayout.LayoutParams(-1,0,1f))
        }else {
        repeat(2){row->
            val rowView=ui.row().apply{setPadding(ui.dp(5),ui.dp(3),ui.dp(5),0)}
            for(col in 0..2){
                val i=row*3+col
                val tab=ui.button(names[i]){select(i)}.apply{
                    setPadding(ui.dp(3),ui.dp(2),ui.dp(3),ui.dp(2));textSize=12f;maxLines=2
                    val icon=ui.context.getDrawable(tabIcons[i])?.apply{setBounds(0,0,ui.dp(15),ui.dp(15))}
                    setCompoundDrawablesRelative(icon,null,null,null);compoundDrawablePadding=ui.dp(4)
                    contentDescription=names[i]
                }
                tabs.add(tab);rowView.addView(tab,LinearLayout.LayoutParams(0,ui.dp(40),1f).apply{if(col<2)marginEnd=ui.dp(3)})
            }
            root.addView(rowView,LinearLayout.LayoutParams(-1,-2))
        }
        root.addView(body,LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=ui.dp(5)})
        }
        select(0)
    }

    /** Same six real controls; reflow on the actual drawer width, including orientation changes. */
    private class ModernGamePager(private val ui:DesktopUi,private val tabs:List<Button>,
                                  private val icons:List<Int>,private val body:FrameLayout):LinearLayout(ui.context) {
        private val nav=ui.col()
        private val navScroll=ScrollView(ui.context).apply{
            isFillViewport=false;isVerticalScrollBarEnabled=false
            addView(nav,FrameLayout.LayoutParams(-1,-2))
        }
        private var wide:Boolean?=null
        init {
            addView(navScroll);addView(body)
            // Expose all real page controls immediately, including before the first traversal.
            // Reflow using measured drawer width on the next measure.
            layoutNav(ui.dp(ui.context.resources.configuration.screenWidthDp.coerceAtLeast(300)))
        }
        private fun layoutNav(width:Int) {
            val useRail=width>=ui.dp(440)
            if(wide!=useRail) {
                wide=useRail
                orientation=if(useRail)HORIZONTAL else VERTICAL
                tabs.forEach{(it.parent as? ViewGroup)?.removeView(it)}
                nav.removeAllViews()
                nav.setPadding(ui.dp(6),ui.dp(4),ui.dp(6),ui.dp(4))
                nav.background=ui.modernBox(DesktopUi.MODERN_SURFACE,if(ui.nova)18 else 12)
                if(useRail) {
                    // The nav has its own vertical scroll so a short landscape never clips tabs.
                    val navWidth=(width*.29f).toInt().coerceIn(ui.dp(122),ui.dp(148))
                    navScroll.layoutParams=LayoutParams(navWidth,-1).apply{
                        marginStart=ui.dp(6);marginEnd=ui.dp(6);bottomMargin=ui.dp(8)
                    }
                    body.layoutParams=LayoutParams(0,-1,1f).apply{marginEnd=ui.dp(6);bottomMargin=ui.dp(6)}
                    navScroll.isVerticalScrollBarEnabled=true
                    tabs.forEachIndexed { index,tab ->
                        tab.gravity=Gravity.START or Gravity.CENTER_VERTICAL
                        tab.setPadding(ui.dp(8),ui.dp(4),ui.dp(5),ui.dp(4))
                        tab.setCompoundDrawablesRelative(navIcon(index),null,null,null)
                        tab.compoundDrawablePadding=ui.dp(7)
                        nav.addView(tab,LayoutParams(-1,ui.dp(48)))
                    }
                }else {
                    navScroll.layoutParams=LayoutParams(-1,-2).apply{marginStart=ui.dp(6);marginEnd=ui.dp(6)}
                    navScroll.isVerticalScrollBarEnabled=false
                    body.layoutParams=LayoutParams(-1,0,1f).apply{topMargin=ui.dp(3);bottomMargin=ui.dp(5)}
                    repeat(2){row->
                        val line=ui.row()
                        repeat(3){col->
                            val i=row*3+col;val tab=tabs[i]
                            tab.gravity=Gravity.CENTER
                            tab.setPadding(ui.dp(2),ui.dp(3),ui.dp(2),ui.dp(3))
                            tab.setCompoundDrawablesRelative(null,navIcon(i),null,null)
                            tab.compoundDrawablePadding=ui.dp(1)
                            line.addView(tab,LayoutParams(0,ui.dp(54),1f).apply{if(col<2)marginEnd=ui.dp(4)})
                        }
                        nav.addView(line,LayoutParams(-1,-2).apply{if(row==0)bottomMargin=ui.dp(4)})
                    }
                }
            }
        }
        override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
            layoutNav(MeasureSpec.getSize(widthMeasureSpec))
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
        private fun navIcon(index:Int)=ui.context.getDrawable(ui.iconRes(icons[index]))?.apply {
            setBounds(0,0,ui.dp(18),ui.dp(18))
        }
    }

    @JvmStatic fun installControlEditor(b:ViewControlMenuBinding,close:Runnable) {
        val root=b.root as LinearLayout
        val ui=DesktopUi(root.context)
        PrismSkin.apply(root)
        val scroll=root.getChildAt(1) as ScrollView
        val body=scroll.getChildAt(0) as LinearLayout
        val icons=mapOf(R.id.add_button to R.drawable.dc_prism_new,R.id.add_drawer to R.drawable.dc_prism_new,
            R.id.add_joystick to R.drawable.dc_prism_new,R.id.load to R.drawable.dc_prism_viewfolder,
            R.id.save to R.drawable.dc_prism_export,R.id.save_and_exit to R.drawable.dc_prism_export,
            R.id.save_and_export to R.drawable.dc_prism_export,R.id.select_default to R.drawable.dc_prism_settings,
            R.id.exit to R.drawable.dc_prism_status_bad)
        for(i in 0 until body.childCount){
            val child=body.getChildAt(i);format(ui,child,icons)
            val lp=child.layoutParams as? LinearLayout.LayoutParams
            lp?.let{it.topMargin=ui.dp(4);it.bottomMargin=ui.dp(3);child.layoutParams=it}
        }
        if(ui.modern) {
            val nodes=(0 until body.childCount).map{body.getChildAt(it)}
            body.removeAllViews()
            var card:LinearLayout?=null
            for(node in nodes) {
                if(node is TextView && node.id==View.NO_ID && !node.isClickable) {
                    node.textSize=15f
                    node.setPadding(ui.dp(3),ui.dp(4),0,ui.dp(6))
                    card=ui.col().apply {
                        background=null
                        setPadding(ui.dp(9),ui.dp(7),ui.dp(9),ui.dp(9))
                        body.addView(this,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(8)})
                    }
                }else if(node.javaClass==View::class.java && node.id==View.NO_ID) continue
                (card?:body).addView(node,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(5)})
            }
        }
        root.removeAllViews();root.setPadding(0,0,0,0);root.background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_BG,if(ui.nova)22 else 14)else ui.box(DesktopUi.WINDOW,DesktopUi.EDGE,0)
        root.isClickable=true
        title(ui,root,ui.tr("Control editor","Редактор управления"),close)
        scroll.isFillViewport=true;body.setPadding(ui.dp(9),ui.dp(8),ui.dp(9),ui.dp(8))
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
    }
}
