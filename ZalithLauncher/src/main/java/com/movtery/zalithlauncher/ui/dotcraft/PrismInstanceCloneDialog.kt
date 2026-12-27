package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.Gravity
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.version.PrismInstanceClone
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.PrismInstanceClone.Part
import java.io.File

/** Real selective copy/template workflow, based on the desktop Prism Copy Instance dialog. */
object PrismInstanceCloneDialog {
    fun show(context: Context, source: Version, start: (String, PrismInstanceClone.Options)->Unit): AlertDialog {
        val ui = DesktopUi(context)
        val body = ui.col().apply { setPadding(ui.dp(12),ui.dp(4),ui.dp(12),ui.dp(6)) }
        val tr = ui::tr
        body.addView(ui.text(source.getVersionName(),16,DesktopUi.TEXT,true))
        ui.line(body,tr("Create a separate instance from this one. Your current instance is not changed.",
            "Создайте отдельную сборку на основе этой. Исходная сборка не изменится."))
        val root = File(source.getVersionsFolder())
        val original = source.getVersionName()
        var i=1
        var suggestion=original+tr(" - Copy"," - Копия")
        while(File(root,suggestion).exists()) {
            i++
            suggestion=original+tr(" - Copy "," - Копия ")+i
        }
        val name = ui.edit(tr("New instance name","Название новой сборки"),suggestion)
        name.contentDescription=tr("Instance name","Название сборки")
        ui.settingRow(body,tr("Name","Название"),name,225)
        val g = ui.group(body,tr("What to copy","Что копировать"))
        fun checkbox(parent:LinearLayout,label:String,checked:Boolean):CheckBox = CheckBox(context).apply {
            text=label; isChecked=checked; textSize=13f; setTextColor(DesktopUi.TEXT)
            gravity=Gravity.CENTER_VERTICAL; minHeight=ui.dp(36)
            buttonDrawable=context.getDrawable(R.drawable.dc_qt_check); buttonTintList=null; compoundDrawablePadding=ui.dp(7)
            parent.addView(this,LinearLayout.LayoutParams(-1,-2))
        }
        val profile = checkbox(g,tr("Launcher settings and control profile","Настройки лаунчера и профиль управления"),true)
        val labels=linkedMapOf(
            Part.SETTINGS to tr("Minecraft game settings","Настройки Minecraft"),
            Part.MODS to tr("Mods and configurations","Моды и их настройки"),
            Part.RESOURCE_PACKS to tr("Resource packs","Ресурспаки"),
            Part.SHADER_PACKS to tr("Shader packs","Шейдерпаки"),
            Part.WORLDS to tr("World saves","Сохранения миров"),
            Part.SERVERS to tr("Multiplayer servers","Список серверов"),
            Part.SCREENSHOTS to tr("Screenshots","Скриншоты"),
            Part.NOTES to tr("Instance notes","Заметки сборки")
        )
        val defaults=setOf(Part.SETTINGS,Part.MODS,Part.RESOURCE_PACKS,Part.SHADER_PACKS,Part.NOTES)
        val boxes=labels.mapValues{(part,label)->checkbox(g,label,part in defaults)}
        val row=ui.row()
        g.addView(row,LinearLayout.LayoutParams(-1,-2))
        fun rowButton(label:String, action:()->Unit) = row.addView(ui.button(label,action=action),
            LinearLayout.LayoutParams(0,ui.dp(38),1f).apply{marginEnd=ui.dp(4)})
        rowButton(tr("Template","Шаблон")){boxes.forEach{(part,box)->box.isChecked=part in defaults}}
        rowButton(tr("All","Все")){boxes.values.forEach{it.isChecked=true}}
        rowButton(tr("None","Ничего")){boxes.values.forEach{it.isChecked=false}}
        val full=checkbox(g,tr("Copy entire isolated game folder","Копировать всю изолированную папку игры"),false).apply{isEnabled=source.isIsolation()}
        full.setOnCheckedChangeListener{_,checked->
            boxes.values.forEach { it.isEnabled=!checked }
            for(j in 0 until row.childCount) row.getChildAt(j).isEnabled=!checked
        }
        ui.line(body,if(source.isIsolation()) tr("Template keeps mods and settings but skips worlds, servers and screenshots. Full folder copy also includes other game files.",
            "Шаблон сохраняет моды и настройки без миров, серверов и скриншотов. Полное копирование включает и другие файлы игры.")
            else tr("The game folder is shared. Only selected game files are copied to the new isolated instance.",
                "Папка игры общая. Только выбранные файлы попадут в новую изолированную сборку."))
        val scroll=ui.scrolling(body)
        val dialog=PrismAlertDialog.Builder(context).setTitle(tr("Copy instance","Копировать сборку"))
            .setView(scroll).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Create copy","Создать копию"),null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value=name.text.toString().trim()
                when {
                    !PrismInstanceClone.validateName(value) -> name.error=tr("Invalid instance name","Недопустимое название сборки")
                    java.nio.file.Files.exists(File(root,value).toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS) -> name.error=tr("This instance already exists","Такая сборка уже существует")
                    source.getVersionInfo()?.let { it.loaderInfo?.isNotEmpty()==true && it.minecraftVersion==value }==true ->
                        name.error=tr("Cannot replace the base Minecraft version","Нельзя использовать имя базовой версии Minecraft")
                    else -> {
                        val parts=boxes.filterValues{it.isChecked}.keys.toSet()
                        dialog.dismiss()
                        start(value,PrismInstanceClone.Options(parts,profile.isChecked,full.isChecked))
                    }
                }
            }
        }
        dialog.show()
        return dialog
    }
}
