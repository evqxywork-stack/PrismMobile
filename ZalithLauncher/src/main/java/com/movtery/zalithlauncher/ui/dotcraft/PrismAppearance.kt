package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.util.AtomicFile
import java.io.File

/**
 * Independent global appearance, shared by launcher and separate game process.
 * Atomic small-file storage avoids stale per-process SharedPreferences caches.
 * Existing users retain the Classic interface; invalid settings fail to Classic.
 */
object PrismAppearance {
    enum class Mode { CLASSIC, MODERN, NEXT }
    private fun file(context:Context)=AtomicFile(File((context.applicationContext?:context).filesDir,"prism-ui-style-v1"))
    @JvmStatic fun get(context:Context):Mode=runCatching {
        val content=file(context).openRead().use {
            val bytes=ByteArray(32)
            val n=it.read(bytes)
            require(n in 1 until bytes.size)
            String(bytes,0,n,Charsets.UTF_8).trim()
        }
        Mode.valueOf(content)
    }.getOrDefault(Mode.CLASSIC)
    @JvmStatic fun isModern(context:Context)=get(context)!=Mode.CLASSIC
    @JvmStatic fun isNext(context:Context)=get(context)==Mode.NEXT
    @JvmStatic @Synchronized fun save(context:Context,mode:Mode):Boolean = runCatching {
        val dest=file(context);val out=dest.startWrite()
        try {
            out.write(mode.name.toByteArray(Charsets.UTF_8))
            dest.finishWrite(out)
        } catch(t:Throwable) {
            dest.failWrite(out)
            throw t
        }
        get(context)==mode
    }.getOrDefault(false)
    fun add(ui:DesktopUi,parent:android.widget.LinearLayout,isBusy:()->Boolean,recreate:()->Unit) {
        val current=get(ui.context)
        val label=ui.tr("Interface design","Дизайн интерфейса")
        fun name(mode:Mode)=when(mode){Mode.CLASSIC->ui.tr("Classic Prism","Классический Prism");Mode.MODERN->ui.tr("Modern","Современный");Mode.NEXT->"Prism Next"}
        val picker=ui.button(name(current)+" ▾"){}.apply {contentDescription=label;minimumHeight=ui.dp(44)}
        ui.settingRow(parent,label,picker,230)
        ui.line(parent,ui.tr("Next adds a personalized workspace and dashboard. Modern and Classic remain available.",
            "Next — персональный рабочий экран с мониторингом. Современный и классический стили остаются доступны."))
        if(current==Mode.NEXT)PrismNextPreferences.add(ui,ui.group(parent,"Prism Next"),isBusy,recreate)
        picker.setOnClickListener {
            PrismMenu.show(picker,label,Mode.entries.map{mode->
                PrismMenu.Item(name(mode),selected=mode==get(ui.context)) {
                    if(mode!=get(ui.context)) {
                        if(isBusy()) android.widget.Toast.makeText(ui.context,ui.tr("Finish active tasks first.","Завершите активные задачи."),android.widget.Toast.LENGTH_SHORT).show()
                        else if(save(ui.context,mode)) recreate()
                        else android.widget.Toast.makeText(ui.context,ui.tr("Could not save appearance.","Не удалось сохранить дизайн."),android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },300)
        }
    }
}
