package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import com.movtery.zalithlauncher.R
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import com.kdt.mcgui.ProgressLayout

/** Compact task status strip and expandable active-work list. Every row is backed by ProgressKeeper. */
class PrismTaskPanel(context:Context):LinearLayout(context) {
    private val ui=DesktopUi(context)
    private val list=ui.col().apply{id=R.id.progress_linear_layout;setPadding(ui.dp(if(ui.modern)9 else 5),ui.dp(4),ui.dp(if(ui.modern)9 else 5),ui.dp(2))}
    private val scroll=ui.scrolling(list).apply{isFillViewport=false;visibility=GONE}
    private val summary=ui.text("",13,DesktopUi.TEXT,ui.modern).apply{id=R.id.progress_textview;maxLines=1;ellipsize=TextUtils.TruncateAt.END}
    private val latest=ui.text("",11,DesktopUi.MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
    private val arrow=ui.text("▴",18,DesktopUi.BLUE,true).apply{id=R.id.progress_flip_arrow;gravity=Gravity.CENTER}
    private val rows=linkedMapOf<String,TaskRow>()
    private val header=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;background=if(ui.modern)ui.clickBox(DesktopUi.MODERN_ELEVATED,DesktopUi.MODERN_ELEVATED) else ui.clickBox(DesktopUi.HEADER,DesktopUi.EDGE);setPadding(ui.dp(if(ui.modern)12 else 9),ui.dp(4),ui.dp(4),ui.dp(4));minimumHeight=ui.dp(if(ui.modern)50 else 46);isFocusable=true}
    private var expanded=false

    init {
        orientation=VERTICAL
        background=if(ui.modern)ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_SURFACE,0) else ui.box(DesktopUi.WINDOW,DesktopUi.EDGE,0)
        val spinner=ProgressBar(context,null,android.R.attr.progressBarStyleSmall).apply{
            id=R.id.progress_generic_progressbar
            indeterminateTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(spinner,LayoutParams(ui.dp(19),ui.dp(19)).apply{marginEnd=ui.dp(9)})
        header.addView(ui.col().apply{gravity=Gravity.CENTER_VERTICAL;addView(summary,LayoutParams(-1,-2));addView(latest,LayoutParams(-1,-2).apply{topMargin=ui.dp(2)})},LayoutParams(0,-2,1f))
        header.addView(arrow,LayoutParams(ui.dp(38),ui.dp(36)))
        header.setOnClickListener{setExpanded(!expanded)}
        addView(scroll,LayoutParams(-1,-2))
        addView(header,LayoutParams(-1,-2))
        visibility=GONE
    }

    fun toggle(){setExpanded(!expanded)}
    private fun setExpanded(value:Boolean){
        expanded=value
        arrow.text=if(expanded)"▾" else "▴"
        scroll.visibility=if(expanded)VISIBLE else GONE
        header.contentDescription=summary.text.toString()+", "+
            if(expanded)ui.tr("Hide task details","Скрыть подробности")else ui.tr("Show task details","Показать подробности")
    }

    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        // Keep the main window usable even with many simultaneous file operations.
        val screenHeight=resources.displayMetrics.heightPixels
        val available=if(MeasureSpec.getMode(heightMeasureSpec)==MeasureSpec.UNSPECIFIED)screenHeight
            else minOf(screenHeight,MeasureSpec.getSize(heightMeasureSpec))
        // adjustResize can leave very little vertical space while a search/notes keyboard is up.
        // Cap against the parent's actual viewport rather than the physical display.
        val cap=minOf(ui.dp(220),(available*.33f).toInt(),(available-ui.dp(if(ui.modern)50 else 46)).coerceAtLeast(0))
        if(expanded){
            scroll.measure(widthMeasureSpec,MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST))
            val want=scroll.measuredHeight
            val lp=scroll.layoutParams
            if(lp.height!=want){lp.height=want;scroll.layoutParams=lp}
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }

    private fun label(key:String):String=when{
        key==ProgressLayout.DOWNLOAD_MINECRAFT->ui.tr("Minecraft files","Файлы Minecraft")
        key==ProgressLayout.UNPACK_RUNTIME->ui.tr("Java runtime","Среда Java")
        key==ProgressLayout.DOWNLOAD_VERSION_LIST->ui.tr("Version catalog","Каталог версий")
        key==ProgressLayout.LOGIN_ACCOUNT->ui.tr("Account","Аккаунт")
        key==ProgressLayout.INSTALL_RESOURCE->ui.tr("Installation","Установка")
        key==ProgressLayout.CHECKING_MODS->ui.tr("Checking mods","Проверка модов")
        key.startsWith("prism-world-utilities")->ui.tr("World utilities","Работа с мирами")
        key=="prism-portable-transfer"->ui.tr("Instance transfer","Перенос сборки")
        else->ui.tr("Background operation","Фоновая операция")
    }
    private fun icon(key:String):Int=when{
        key==ProgressLayout.DOWNLOAD_MINECRAFT->R.drawable.dc_prism_minecraft
        key==ProgressLayout.UNPACK_RUNTIME->R.drawable.dc_prism_java
        key==ProgressLayout.LOGIN_ACCOUNT->R.drawable.dc_prism_accounts
        key==ProgressLayout.CHECKING_MODS->R.drawable.dc_prism_loadermods
        key.startsWith("prism-world-utilities")->R.drawable.dc_prism_worlds
        key=="prism-portable-transfer"->R.drawable.dc_prism_export
        else->R.drawable.dc_prism_refresh
    }
    private fun message(task:ProgressKeeper.TaskSnapshot):String=runCatching{
        if(task.resource>0)context.getString(task.resource,*task.arguments())
        else task.arguments().firstOrNull()?.toString().orEmpty()
    }.getOrDefault("").ifBlank{ui.tr("Working…","Выполняется…")}

    fun render(tasks:List<ProgressKeeper.TaskSnapshot>){
        val keys=tasks.mapTo(hashSetOf()){it.key}
        for(key in rows.keys.toList())if(key !in keys){rows.remove(key)?.let{list.removeView(it)}}
        for(task in tasks){
            val row=rows.getOrPut(task.key){TaskRow(context).also{list.addView(it,LayoutParams(-1,-2).apply{bottomMargin=ui.dp(if(ui.modern)4 else 1)})}}
            row.bind(label(task.key),icon(task.key),message(task),task.progress)
        }
        summary.text=context.getString(R.string.progresslayout_tasks_in_progress,tasks.size)
        latest.text=tasks.lastOrNull()?.let{
            val progress=if(it.progress in 1..100)" · ${it.progress}%"else ""
            "${label(it.key)}$progress · ${message(it)}"
        }.orEmpty()
        if(tasks.isEmpty())setExpanded(false)
        visibility=if(tasks.isEmpty())GONE else VISIBLE
        setExpanded(expanded)
    }

    private class TaskRow(context:Context):LinearLayout(context){
        private val ui=DesktopUi(context)
        private val iconView=ImageView(context).apply{scaleType=ImageView.ScaleType.FIT_CENTER;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
        private val title=ui.text("",13,DesktopUi.TEXT,ui.modern).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END}
        private val percent=ui.text("",12,if(ui.modern)DesktopUi.BLUE else DesktopUi.TEXT,false).apply{gravity=Gravity.END}
        private val detail=ui.text("",12,DesktopUi.MUTED).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END}
        private data class State(val name:String,val icon:Int,val message:String,val progress:Int)
        private var bound:State?=null
        private val bar=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply{
            max=100;progressTintList=ColorStateList.valueOf(DesktopUi.BLUE)
            progressBackgroundTintList=ColorStateList.valueOf(if(ui.modern)DesktopUi.MODERN_ELEVATED else DesktopUi.EDGE)
            indeterminateTintList=ColorStateList.valueOf(DesktopUi.BLUE)
        }
        init {
            orientation=VERTICAL;background=android.graphics.drawable.ColorDrawable(if(ui.modern)DesktopUi.MODERN_SURFACE else DesktopUi.TABLE)
            setPadding(ui.dp(if(ui.modern)10 else 8),ui.dp(if(ui.modern)6 else 4),ui.dp(if(ui.modern)10 else 8),ui.dp(if(ui.modern)8 else 5))
            addView(ui.row().apply{
                gravity=Gravity.CENTER_VERTICAL
                addView(iconView,LayoutParams(ui.dp(19),ui.dp(19)).apply{marginEnd=ui.dp(6)})
                addView(title,LayoutParams(0,-2,1f));addView(percent,LayoutParams(-2,-2))
            },LayoutParams(-1,-2))
            addView(detail,LayoutParams(-1,-2).apply{topMargin=ui.dp(2)})
            addView(bar,LayoutParams(-1,ui.dp(if(ui.modern)4 else 5)).apply{topMargin=ui.dp(6)})
        }
        fun bind(name:String,icon:Int,message:String,progress:Int){
            val next=State(name,icon,message,progress)
            if(next==bound)return
            if(bound?.name!=name)title.text=name
            if(bound?.icon!=icon)iconView.setImageResource(icon)
            if(bound?.message!=message)detail.text=message
            bound=next
            // Legacy callers publish 0 when a stage has no known total; never invent completion.
            val measured=progress in 1..100
            percent.text=if(measured)"$progress%" else ui.tr("Working","В работе")
            bar.isIndeterminate=!measured;if(measured)bar.progress=progress
            contentDescription="$name, $message, ${percent.text}"
        }
    }
}
