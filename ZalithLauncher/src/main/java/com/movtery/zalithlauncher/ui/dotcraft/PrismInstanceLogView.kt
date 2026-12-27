package com.movtery.zalithlauncher.ui.dotcraft

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.*
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.version.PrismInstanceInspection
import java.io.File

/** Prism-style live log tools, bounded recent tail, non-destructive clear and real match navigation. */
class PrismInstanceLogView(
    context:Context,
    private val source:File,
    live:Boolean=true,
    private val share:(()->Unit)?=null
):LinearLayout(context){
    private val ui=DesktopUi(context)
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val status=ui.text("",12,DesktopUi.MUTED).apply {
        maxLines=2;setPadding(ui.dp(5),ui.dp(2),ui.dp(5),ui.dp(4))
    }
    private val log=ui.text("",12).apply {
        typeface=Typeface.MONOSPACE;setTextIsSelectable(true)
        gravity=Gravity.TOP or Gravity.START;setPadding(ui.dp(7),ui.dp(7),ui.dp(7),ui.dp(7))
    }
    private val viewport=ScrollView(context).apply {
        isFillViewport=true;if(ui.modern)background=ui.modernBox(DesktopUi.MODERN_BG,10)else setBackgroundColor(DesktopUi.TABLE)
    }
    private val horizontal=HorizontalScrollView(context).apply{isFillViewport=true}
    private val keep=checkbox(tr("Keep updating","Автообновление"),live)
    private val wrap=checkbox(tr("Wrap lines","Перенос строк"),true)
    private val search=ui.edit(tr("Search in displayed log","Поиск по журналу"))
    private var plain=""
    private var lastFile:Pair<Long,Long>?=null
    private var query=""
    private var found=-1
    private var truncated=false
    private var generation=0
    private var loading=false
    private var cleared=false

    private val updater=object:Runnable{
        override fun run(){if(isAttachedToWindow){if(keep.isChecked)load(false);postDelayed(this,2000)}}
    }
    init{
        orientation=VERTICAL
        background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,12)else ui.box(DesktopUi.SETTINGS_TAB,DesktopUi.EDGE)
        setPadding(ui.dp(5),ui.dp(4),ui.dp(5),ui.dp(4))
        val tools=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        tools.addView(keep,LayoutParams(-2,ui.dp(if(ui.modern)42 else 36)))
        tools.addView(wrap,LayoutParams(-2,ui.dp(if(ui.modern)42 else 36)))
        fun action(label:String,doIt:()->Unit){
            val b=ui.button(label,action=doIt)
            tools.addView(b,LayoutParams(-2,ui.dp(if(ui.modern)42 else 34)).apply{marginStart=ui.dp(3)})
        }
        action(tr("Copy","Копировать")){ val manager=context.getSystemService(ClipboardManager::class.java);manager?.setPrimaryClip(ClipData.newPlainText(source.name,plain));toast(tr("Displayed log copied","Журнал скопирован")) }
        share?.let{ cb -> action(tr("Share logs","Поделиться логами"),cb) }
        action(tr("Clear view","Очистить вид")){
            generation++;loading=false;plain="";found=-1;log.text=""
            keep.isChecked=false;cleared=true;status.text=tr("View cleared; the original file is unchanged","Вид очищен; исходный файл не изменён")
        }
        action(tr("Reload","Обновить")){load(true)}
        action(tr("Bottom","Вниз")){viewport.post{viewport.scrollTo(0,log.height)}}
        addView(HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=true;addView(tools,FrameLayout.LayoutParams(-2,-1))},LayoutParams(-1,ui.dp(if(ui.modern)46 else 40)))
        val searchBar=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        search.setSingleLine(true);search.contentDescription=tr("Search log","Поиск в журнале")
        searchBar.addView(search,LayoutParams(0,ui.dp(if(ui.modern)42 else 36),1f))
        searchBar.addView(ui.button(tr("Find","Найти")){find(true)},LayoutParams(-2,ui.dp(if(ui.modern)42 else 36)).apply{marginStart=ui.dp(4)})
        searchBar.addView(ui.button(tr("Next","Далее")){find(false)},LayoutParams(-2,ui.dp(if(ui.modern)42 else 36)).apply{marginStart=ui.dp(4)})
        addView(searchBar,LayoutParams(-1,ui.dp(if(ui.modern)46 else 39)))
        installLogLayout(true)
        addView(viewport,LayoutParams(-1,0,1f))
        addView(status,LayoutParams(-1,-2))
        keep.setOnCheckedChangeListener{_,checked->if(checked)load(true)}
        wrap.setOnCheckedChangeListener{_,checked->installLogLayout(checked)}
        load(true)
    }
    private fun checkbox(label:String,checked:Boolean)=CheckBox(context).apply{
        text=label;isChecked=checked;textSize=12f;setTextColor(DesktopUi.TEXT)
        buttonDrawable=context.getDrawable(R.drawable.dc_qt_check);buttonTintList=null;compoundDrawablePadding=ui.dp(4)
    }
    private fun installLogLayout(wrapped:Boolean){
        val y=viewport.scrollY
        (log.parent as? android.view.ViewGroup)?.removeView(log)
        viewport.removeAllViews()
        log.setHorizontallyScrolling(!wrapped)
        if(wrapped)viewport.addView(log,FrameLayout.LayoutParams(-1,-2))
        else{
            horizontal.addView(log,FrameLayout.LayoutParams(-2,-2))
            viewport.addView(horizontal,FrameLayout.LayoutParams(-1,-2))
        }
        viewport.post{viewport.scrollTo(0,y)}
    }
    private fun renderStatus(){
        status.text=when{
            !source.exists()->tr("No log yet. Launch Minecraft to generate it.","Журнал ещё не создан. Запустите Minecraft.")
            plain.isBlank()->tr("Log is empty","Журнал пуст")
            else->listOf(source.name,
                tr("${plain.length} chars","${plain.length} симв."),
                if(truncated)tr("recent tail (up to 160 KB)","последние 160 КБ")else tr("full text","полный текст")
            ).joinToString(" · ")
        }
    }
    private fun load(force:Boolean){
        val metadata=source.length() to source.lastModified()
        if(!force && (metadata==lastFile || loading || cleared))return
        if(loading && !force)return
        val atBottom=viewport.scrollY+viewport.height >= log.height-ui.dp(20)
        val y=viewport.scrollY
        val token=++generation
        loading=true
        cleared=false
        fun apply(result:Result<PrismInstanceInspection.Log>){
            if(token!=generation)return
            loading=false
            result.onSuccess{data->
                lastFile=metadata;truncated=data.truncated
                if(plain!=data.text){plain=data.text;found=-1;log.text=plain}
                renderStatus()
                viewport.post{if(atBottom&&keep.isChecked)viewport.scrollTo(0,log.height)else viewport.scrollTo(0,y)}
            }.onFailure{
                status.text=tr("Cannot read log (missing, damaged or oversized)","Не удалось прочитать журнал (файл отсутствует, повреждён или слишком велик)")
            }
        }
        // Regular file reads seek directly to a bounded 160 KB tail; gzip may require decompression on a worker.
        if(source.name.endsWith(".gz",true)){
            status.text=tr("Reading compressed log…","Чтение сжатого журнала…")
            Thread{
                val result=runCatching{PrismInstanceInspection.readLog(source)}
                post{if(isAttachedToWindow)apply(result)}
            }.apply{name="Prism log reader"}.start()
        }else apply(runCatching{PrismInstanceInspection.readLog(source)})
    }
    private fun find(reset:Boolean){
        val needle=search.text.toString()
        if(needle.isBlank())return
        val start=if(reset||needle!=query||found<0)0 else found+needle.length
        query=needle
        found=plain.indexOf(needle,start,ignoreCase=true)
        if(found<0&&start>0)found=plain.indexOf(needle,ignoreCase=true)
        if(found<0){toast(tr("No matches","Совпадений нет"));log.text=plain;return}
        log.text=SpannableString(plain).apply {
            setSpan(BackgroundColorSpan(DesktopUi.SELECT),found,found+needle.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        log.post{val layout=log.layout?:return@post;val line=layout.getLineForOffset(found.coerceIn(0,plain.length));viewport.smoothScrollTo(0,layout.getLineTop(line))}
        status.text=tr("Match at character ${found+1}","Совпадение на символе ${found+1}")
    }
    private fun toast(value:String)=Toast.makeText(context,value,Toast.LENGTH_SHORT).show()
    override fun onAttachedToWindow(){super.onAttachedToWindow();removeCallbacks(updater);postDelayed(updater,2000)}
    override fun onDetachedFromWindow(){generation++;loading=false;removeCallbacks(updater);super.onDetachedFromWindow()}
}
