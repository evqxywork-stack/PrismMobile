package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.graphics.GraphicsCheck
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.plugins.driver.Driver
import com.movtery.zalithlauncher.plugins.driver.DriverPluginManager
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.task.TaskExecutors
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.security.MessageDigest

/** Select an installed driver for the next launch, keep one reversible previous selection.
 * No binaries downloaded or loaded by this dialog. */
object PrismDriverDialog {
    fun show(activity:Activity,version:Version?):AlertDialog{
        val ui=DesktopUi(activity)
        fun tr(en:String,ru:String)=ui.tr(en,ru)
        val prefs=activity.getSharedPreferences("prism_driver_history",Context.MODE_PRIVATE)
        val key=if(version==null)"global" else "instance:"+MessageDigest.getInstance("SHA-256")
            .digest(version.getVersionPath().absolutePath.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
        fun current()=version?.getVersionConfig()?.getDriver() ?: AllSettings.driver.getValue()
        var device:GraphicsCheck.Device?=null
        var entries=emptyList<Driver>()
        var status=""
        var checking=true
        var generation=0
        val body=ui.col().apply{setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))}
        val root=ui.col()
        val scroll=ui.scrolling(body)
        root.addView(scroll,LinearLayout.LayoutParams(-1,(activity.resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(140),ui.dp(540))))
        val pages=PrismAuxPages(ui,body,scroll,root,listOf(tr("Drivers","Драйверы"),tr("Device","Устройство"),tr("Restore","Откат")))
        val dialog=PrismAlertDialog.Builder(activity).setTitle(tr("GPU driver manager","Менеджер драйверов GPU"))
            .setView(root).setPositiveButton(tr("Close","Закрыть"),null).create()
        fun available(id:String)=id.isBlank()&&version!=null||entries.any{it.driver==id}
        fun display(id:String)=if(id.isBlank())tr("Inherit global","Общий драйвер") else id
        fun save(id:String):Boolean{
            if(!available(id)||ProgressKeeper.hasOngoingTasks()||version?.isValid()==false)return false
            val before=current()
            if(before==id)return true
            return runCatching{
                if(version==null){AllSettings.driver.put(id).save();DriverPluginManager.setDriverByName(id)}
                else {
                    val config=version.getVersionConfig()
                    config.setDriver(id)
                    try{config.saveWithThrowable()}catch(t:Throwable){config.setDriver(before);throw t}
                }
                prefs.edit().putString(key,before).apply()
                true
            }.getOrDefault(false)
        }
        lateinit var render:()->Unit
        fun select(id:String,thirdParty:Boolean){
            if(thirdParty){
                PrismAlertDialog.Builder(activity).setTitle(tr("Use third-party native driver?","Использовать сторонний нативный драйвер?"))
                    .setMessage(tr("Native plugins execute code in the game process. Only select a driver APK you installed from a source you trust. Compatibility is not proven. The previous choice can be restored.",
                        "Нативные плагины выполняют код в процессе игры. Выбирайте только APK драйвера из доверенного источника. Совместимость не подтверждена; можно восстановить прежний выбор."))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(tr("Use","Применить")){_,_->
                        status=if(save(id))tr("Saved for next launch.","Сохранено для следующего запуска.")else tr("Could not save.","Не удалось сохранить.")
                        render()
                    }.show()
            }else{
                status=if(save(id))tr("Saved for next launch.","Сохранено для следующего запуска.")else tr("Could not save.","Не удалось сохранить.")
                render()
            }
        }
        fun refresh(){
            checking=true;val token=++generation;render()
            TaskExecutors.getDefault().submit{
                val result=runCatching{
                    DriverPluginManager.refresh(activity.applicationContext)
                    DriverPluginManager.entries() to GraphicsCheck.inspect(activity.applicationContext,version).device
                }
                TaskExecutors.runInUIThread{
                    if(token==generation&&dialog.isShowing&&!activity.isDestroyed){
                        checking=false
                        result.onSuccess{entries=it.first;device=it.second}
                            .onFailure{entries=DriverPluginManager.entries();status=tr("GPU probe unavailable.","Проба GPU недоступна.")}
                        render()
                    }
                }
            }
        }
        render={
            pages.remember()
            body.removeAllViews()
            pages.reset()
            val d=device
            val graphics=ui.group(pages.page(1),tr("Device and current choice","Устройство и текущий выбор"))
            ui.valueRow(graphics,tr("Profile","Профиль"),version?.getVersionName()?:tr("Global","Общий"))
            ui.valueRow(graphics,tr("Selected","Выбрано"),display(current()),fieldWidth=210)
            ui.valueRow(graphics,"GPU",d?.glesProbe?:tr("Not verified","Не проверено"),fieldWidth=210)
            ui.valueRow(graphics,"Vulkan",d?.vulkanVersion?.let(GraphicsCheck::versionLabel)?:tr("Unknown","Неизвестно"))
            ui.line(graphics,tr("Android's API capability and a GLES probe do not prove Vulkan terrain rendering. Test a new world before declaring compatibility.",
                "Возможности Android и проба GLES не доказывают отрисовку мира Vulkan. Для проверки запустите тестовую сборку."))
            val list=ui.group(pages.page(0),tr("Installed driver versions","Установленные версии драйверов"))
            if(ui.modern){
                ui.line(list,tr("Current selection: ","Текущий выбор: ")+display(current()))
                if(status.isNotBlank())ui.line(list,status)
            }
            if(checking)ui.line(list,tr("Reading driver inventory…","Чтение списка драйверов…"))
            else{
                val adreno=d?.glesProbe?.contains("Adreno",true)==true
                if(version!=null) ui.choiceRow(list,tr("Inherit global","Общий драйвер"),"",current().isBlank(),!ProgressKeeper.hasOngoingTasks()){select("",false)}
                entries.forEach{item->
                    val system=item.driver=="System Vulkan"
                    val enabled=system||item.driver=="Turnip"||(adreno&&Build.VERSION.SDK_INT>=28&&(item.version!=null||item.packageName!=null))
                    val selected=current()==item.driver
                    val label=if(item.packageName!=null) item.label+" · "+item.version.orEmpty() else item.driver
                    val desc=when {
                        system->tr("System driver; recommended for recent Adreno and non-Adreno GPU.","Системный драйвер; рекомендуется новым Adreno и другим GPU.")
                        item.driver=="Turnip"->tr("Automatic selection: modern games prefer system Vulkan.","Автовыбор: новые версии предпочитают системный Vulkan.")
                        item.packageName!=null->item.packageName+" · "+tr("Installed plugin; ABI checked, GPU compatibility unknown.","Установленный плагин; ABI проверен, совместимость GPU неизвестна.")
                        else->(item.version?:tr("Library unavailable","Библиотека недоступна"))+" · "+tr("Force bundled version; experimental on newer GPUs.","Принудительно встроенная версия; экспериментально для новых GPU.")
                    }
                    ui.choiceRow(list,label,desc,selected,enabled&&!ProgressKeeper.hasOngoingTasks()){select(item.driver,item.packageName!=null)}
                }
                if(entries.none{it.packageName!=null})ui.line(list,tr("No compatible extracted FCL driver APKs found. Install a trusted driver plugin in Android, then refresh. Arbitrary Turnip ZIPs are not loaded.",
                    "Совместимых FCL-плагинов не найдено. Установите доверенный APK драйвера в Android и обновите список. Произвольные ZIP Turnip не загружаются."))
            }
            val recovery=ui.group(pages.page(2),tr("Recovery","Восстановление"))
            val previous=prefs.getString(key,null)
            ui.addButton(recovery,tr("Roll back to previous driver","Откатить к предыдущему драйверу")+(previous?.let{" • "+display(it)}?:"")){
                previous?.let{select(it,entries.any{e->e.driver==it&&e.packageName!=null})}
            }.isEnabled=!checking&&previous!=null&&available(previous)&&previous!=current()
            ui.addButton(recovery,tr("Refresh installed drivers","Обновить список драйверов")){refresh()}.isEnabled=!checking
            ui.addButton(recovery,tr("Graphics compatibility test","Проверка совместимости графики")){
                dialog.dismiss();GraphicsCheckDialog.show(activity,version)
            }
            if(status.isNotBlank()&&(!ui.modern))ui.line(body,status)
            if(ui.modern&&status.isNotBlank())ui.line(recovery,status)
        }
        dialog.setOnDismissListener{generation++}
        dialog.setOnShowListener{refresh()}
        dialog.show()
        return dialog
    }
}
