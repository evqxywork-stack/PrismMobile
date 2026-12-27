package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.feature.update.PrismRelease
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Update Center: never uses upstream Zalith's APK channel. Private sources are imported via SAF. */
class PrismUpdateDialog : DialogFragment() {
    companion object {
        const val TAG="PrismUpdateCenter"
        private const val PREFS="prism_launcher_update"
        private val executor=Executors.newSingleThreadExecutor()
        private val checking=AtomicBoolean(false)
        fun show(owner:Fragment) {
            val fm=owner.parentFragmentManager
            if(fm.findFragmentByTag(TAG)==null)PrismUpdateDialog().show(fm,TAG)
        }
        private fun prefs(c:Context)=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        private fun readChannel(app:Context,url:String,document:String):PrismRelease=
            if(url.isNotBlank())PrismRelease.open(url){PrismRelease.parse(it,app.packageName)}
            else requireNotNull(app.contentResolver.openInputStream(Uri.parse(document))).use{PrismRelease.parse(it,app.packageName)}
        private fun sameChannel(app:Context,url:String,doc:String):Boolean {
            val p=prefs(app)
            return p.getString("feed",null).orEmpty()==url && p.getString("document",null).orEmpty()==doc
        }
        /** Store success after a parsed manifest, not before a network or provider operation. */
        private fun readRecorded(app:Context,url:String,doc:String):PrismRelease {
            try {
                val result=readChannel(app,url,doc)
                if(sameChannel(app,url,doc))prefs(app).edit().putLong("last_success",System.currentTimeMillis())
                    .putString("last_status","ok").apply()
                return result
            } catch(e:Exception) {
                val status=when(e) {
                    is SecurityException -> "access"
                    is java.io.FileNotFoundException -> if(url.isBlank()) "access" else "network"
                    is java.io.IOException -> "network"
                    else -> "invalid"
                }
                if(sameChannel(app,url,doc))prefs(app).edit().putLong("last_failure",System.currentTimeMillis())
                    .putString("last_status",status).apply()
                throw e
            }
        }
        private fun resetCadence(editor:android.content.SharedPreferences.Editor)=editor.remove("last").remove("last_success")
            .remove("last_failure").remove("last_status")
        @JvmStatic fun checkOnLaunch(activity:Activity){
            val p=prefs(activity)
            val url=p.getString("feed",null).orEmpty()
            val document=p.getString("document",null).orEmpty()
            val now=System.currentTimeMillis()
            if(!p.getBoolean("auto",false)||(url.isBlank()&&document.isBlank())||
                !com.movtery.zalithlauncher.feature.update.UpdateCheckCadence.due(now,p.getLong("last_success",0),p.getLong("last_failure",0)) ||
                !checking.compareAndSet(false,true))return
            val app=activity.applicationContext
            executor.execute{
                try{
                    val release=readRecorded(app,url,document)
                    if(sameChannel(app,url,document)&&release.code>PrismRelease.installedCode(app)){
                        activity.runOnUiThread{
                            if(!activity.isFinishing&&!activity.isDestroyed){
                                val ui=DesktopUi(activity)
                                Toast.makeText(activity,ui.tr("Prism Mobile ${release.version} available. Open Help → Updates.",
                                    "Доступен Prism Mobile ${release.version}. Откройте Справка → Обновления."),Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }catch(_:Exception){ /* manual check displays the failure, no notification spam */ }
                finally{checking.set(false)}
            }
        }
    }
    private lateinit var ui:DesktopUi
    private lateinit var body:LinearLayout
    private lateinit var pages:PrismAuxPages
    private var release:PrismRelease?=null
    private var selectedDocument:Uri?=null
    private var staged:File?=null
    private var busy=false
    private var status=""
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val manifestPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)work(tr("Reading release manifest…","Чтение манифеста релиза…"),{
            requireNotNull(it.contentResolver.openInputStream(uri)).use{stream->PrismRelease.parse(stream,it.packageName)}
        }){selectedDocument=uri;accept(it)}
    }
    private val apkPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){
            val expected=release
            work(tr("Verifying APK…","Проверка APK…"),{
                requireNotNull(it.contentResolver.openInputStream(uri)).use{input->PrismRelease.stage(it,input,expected)}
            }){staged?.delete();staged=it;status=tr("APK verified. Install through Android.","APK проверен. Установите через Android.")}
        }
    }
    override fun onCreateDialog(savedInstanceState:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        body=ui.col().apply{setPadding(ui.dp(9),ui.dp(5),ui.dp(9),ui.dp(5))}
        val scroll=ui.scrolling(body)
        val root=ui.col()
        val height=(resources.displayMetrics.heightPixels-ui.dp(160)).coerceIn(ui.dp(150),ui.dp(580))
        root.addView(scroll,LinearLayout.LayoutParams(-1,height))
        pages=PrismAuxPages(ui,body,scroll,root,listOf(tr("Channel","Канал"),tr("Release","Релиз"),tr("History","История")))
        draw()
        return PrismAlertDialog.Builder(requireContext()).setTitle(tr("Prism Mobile updates","Обновления Prism Mobile"))
            .setView(root).setPositiveButton(tr("Close","Закрыть"),null).create()
    }
    private fun accept(item:PrismRelease){
        release=item
        val p=prefs(requireContext())
        val history=runCatching{org.json.JSONArray(p.getString("history","[]"))}.getOrElse{org.json.JSONArray()}
        val updated=org.json.JSONArray()
        updated.put(org.json.JSONObject().put("code",item.code).put("version",item.version).put("changes",item.changes))
        for(i in 0 until history.length()){
            if(updated.length()>=6)break
            val row=history.optJSONObject(i)?:continue
            if(row.optLong("code")!=item.code)updated.put(row)
        }
        p.edit().putString("history",updated.toString()).apply()
        staged?.delete();staged=null
        status=if(item.code>PrismRelease.installedCode(requireContext()))tr("A newer release is available.","Доступен новый релиз.")
        else tr("This release is not newer than the installed app.","Этот релиз не новее установленного приложения.")
    }
    private fun draw(){
        pages.remember()
        body.removeAllViews()
        if(ui.modern&&status.isNotBlank())ui.line(body,status)
        pages.reset()
        pages.setNavigationEnabled(!busy)
        val p=prefs(requireContext())
        val config=ui.group(pages.page(0),tr("Release channel","Канал обновлений"))
        val ver=requireContext().packageManager.getPackageInfo(requireContext().packageName,0).versionName.orEmpty()
        ui.valueRow(config,tr("Installed version","Установленная версия"),ver)
        val checkedAt=maxOf(p.getLong("last_success",0),p.getLong("last_failure",0))
        val lastStatus=when(p.getString("last_status","")){
            "ok"->tr("Manifest verified","Манифест проверен")
            "access"->tr("File access lost; select the original again","Нет доступа; выберите исходный файл заново")
            "network"->tr("Network or provider unavailable; automatic retry later","Сеть или провайдер недоступны; повтор позже")
            "invalid"->tr("Invalid or incompatible manifest","Манифест некорректен или несовместим")
            else->tr("Not checked","Не проверялось")
        }
        val checked=if(checkedAt>0)android.text.format.DateFormat.getDateFormat(requireContext()).format(java.util.Date(checkedAt))+
            " "+android.text.format.DateFormat.getTimeFormat(requireContext()).format(java.util.Date(checkedAt)) else ""
        ui.line(config,tr("Last channel check: ","Последняя проверка канала: ")+lastStatus+if(checked.isBlank())"" else " · "+checked)
        ui.line(config,tr("Use a trusted HTTPS JSON feed or select a release JSON from Drive. Private Drive files require the signed-in file picker.",
            "Укажите доверенный HTTPS-адрес JSON или выберите манифест релиза с Диска. Приватные файлы Drive доступны через системный выбор файлов."))
        val edit=ui.edit("https://…/release.json",p.getString("feed","").orEmpty())
        ui.settingRow(config,tr("Manifest URL","Адрес манифеста"),edit,230)
        ui.addButton(config,tr("Save channel","Сохранить канал")) {
            runCatching{
                val s=edit.text.toString().trim();val feed=if(s.isEmpty())"" else PrismRelease.https(s)
                resetCadence(p.edit().putString("feed",feed)).apply()
                status=tr("Channel saved.","Канал сохранён.")
            }.onFailure{status=tr("Enter a valid HTTPS address.","Укажите корректный HTTPS-адрес.")}
            draw()
        }.isEnabled=!busy
        config.addView(CheckBox(requireContext()).apply{
            text=tr("Check on launch (configured channel only)","Проверять при запуске (только с заданным каналом)")
            setTextColor(DesktopUi.TEXT);isChecked=p.getBoolean("auto",false)
            if(ui.modern){minHeight=ui.dp(48);minimumHeight=ui.dp(48)}
            setOnCheckedChangeListener{_,checked->p.edit().putBoolean("auto",checked).apply()}
            isEnabled=!busy
        })
        ui.addButton(config,tr("Check for updates","Проверить обновления"),true){
            val url=p.getString("feed","").orEmpty()
            val document=p.getString("document","").orEmpty()
            if(url.isBlank()&&document.isBlank()){status=tr("Save a channel URL first, or import a release JSON.","Сначала сохраните адрес канала или импортируйте JSON релиза.");draw()}
            else work(tr("Checking…","Проверка…"),{app->readRecorded(app,url,document)}){selectedDocument=null;accept(it)}
        }.isEnabled=!busy
        ui.addButton(config,tr("Open release JSON from Drive / files","Открыть JSON релиза из Диска / файлов")){manifestPicker.launch(arrayOf("application/json","text/plain","application/octet-stream"))}.isEnabled=!busy
        if(p.getString("document","").orEmpty().isNotBlank()){
            ui.line(config,tr("A document channel is saved. Select the original provider file, not a local download. HTTPS takes priority if configured.","Файловый канал сохранён. Выбирайте исходный файл в Диске, а не локальную копию. HTTPS имеет приоритет."))
            ui.addButton(config,tr("Forget document channel","Удалить файловый канал")){
                p.getString("document",null)?.let{old->runCatching{requireContext().contentResolver.releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
                resetCadence(p.edit().remove("document")).apply();draw()
            }.isEnabled=!busy
        }
        if(ui.modern&&release!=null){
            ui.addButton(config,tr("View release details","Сведения о релизе")){pages.select(1)}.isEnabled=!busy
        }
        selectedDocument?.let{uri->
            ui.addButton(config,tr("Use selected document as update channel","Использовать выбранный файл как канал обновлений")){
                runCatching{
                    val resolver=requireContext().contentResolver
                    resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    p.getString("document",null)?.takeIf{it!=uri.toString()}?.let{old->runCatching{resolver.releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
                    resetCadence(p.edit().putString("document",uri.toString()).putString("feed","")).apply()
                    status=tr("Document channel saved. Only this file will be checked.","Канал сохранён. Будет проверяться только этот файл.")
                }.onFailure{status=tr("This provider doesn't allow persistent access. Use manual import.","Этот провайдер не даёт постоянный доступ. Используйте ручной импорт.")}
                draw()
            }.isEnabled=!busy
        }
        val details=ui.group(pages.page(1),tr("Release details","Сведения о релизе"))
        val item=release
        if(item!=null){
            ui.valueRow(details,tr("Version","Версия"),item.version)
            ui.valueRow(details,tr("Size","Размер"),"${item.bytes/1024/1024} MiB")
            ui.line(details,"SHA-256: ${item.sha256}")
            ui.line(details,item.changes.ifBlank{tr("No change notes.","Нет списка изменений.")})
            if(item.code>PrismRelease.installedCode(requireContext())){
                item.download?.let{url->
                    ui.line(details,tr("Download host: ","Сервер загрузки: ")+java.net.URI(url).host)
                    ui.addButton(details,tr("Download and verify APK","Скачать и проверить APK"),true){
                        work(tr("Downloading and verifying…","Загрузка и проверка…"),{app->PrismRelease.open(url){PrismRelease.stage(app,it,item)}}){
                            staged?.delete();staged=it;status=tr("APK verified. Install through Android.","APK проверен. Установите через Android.")
                        }
                    }.isEnabled=!busy
                }
                item.page?.let{url->
                    ui.line(details,tr("Release host: ","Страница релиза: ")+java.net.URI(url).host)
                    ui.addButton(details,tr("Open release page","Открыть страницу релиза")){
                        runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
                            .onFailure{status=tr("No browser available.","Браузер недоступен.");draw()}
                    }.isEnabled=!busy
                }
            }
        } else ui.line(details,tr("No release selected. You may verify a new APK directly.","Релиз не выбран. Можно проверить новый APK напрямую."))
        if(item!=null)ui.addButton(details,tr("Clear selected manifest","Сбросить выбранный манифест")){
            release=null;selectedDocument=null;staged?.delete();staged=null;status="";draw()
        }.isEnabled=!busy
        ui.addButton(details,tr("Select and verify APK","Выбрать и проверить APK")){apkPicker.launch(arrayOf("application/vnd.android.package-archive","application/octet-stream","*/*"))}.isEnabled=!busy
        ui.addButton(details,tr("Install verified update","Установить проверенное обновление"),true){install()}.isEnabled=!busy&&staged?.isFile==true
        if(status.isNotBlank()&&!ui.modern)ui.line(body,status)
        val history=ui.group(pages.page(2),tr("Change history","История изменений"))
        ui.line(history,tr("0.10.10 • Game-only internal audio recording","0.10.10 • Запись внутреннего звука игры"))
        ui.line(history,tr("0.10.9 • Fixed instance version selection","0.10.9 • Исправлен выбор версии сборки"))
        ui.line(history,tr("0.10.8 • Compact UI, per-instance controllers, storage health","0.10.8 • Компактный интерфейс, профили геймпада, хранилище"))
        runCatching{org.json.JSONArray(p.getString("history","[]"))}.getOrNull()?.let{items->
            for(i in 0 until minOf(items.length(),6)){
                val row=items.optJSONObject(i)?:continue
                ui.line(history,row.optString("version")+" • "+row.optString("changes"))
            }
        }
        ui.line(pages.page(1),tr("The package, version and signing certificates must match this app. Android always asks before installation. No automatic APK installation.",
            "Проверяются пакет, версия и сертификаты подписи. Android всегда запрашивает подтверждение установки. Автоматической установки APK нет."))
    }
    private fun install(){
        val file=staged?.takeIf{it.isFile}?:return
        if(ProgressKeeper.hasOngoingTasks()||runCatching{
            com.movtery.zalithlauncher.feature.world.WorldArchives.requireGameStopped(requireContext())
        }.isFailure){status=tr("Close Minecraft and finish active tasks first.","Закройте Minecraft и завершите активные задачи.");draw();return}
        runCatching{
            val context=requireContext()
            if(!context.packageManager.canRequestPackageInstalls()){
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${context.packageName}")))
                status=tr("Allow installation and then tap Install again.","Разрешите установку и снова нажмите «Установить».")
                draw();return
            }
            val uri=FileProvider.getUriForFile(context,"${context.packageName}.provider",file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure{status=tr("Unable to open Android installer.","Не удалось открыть установщик Android.");draw()}
    }
    private fun <T> work(message:String,action:(Context)->T,success:(T)->Unit){
        if(busy)return
        busy=true;status=message;draw()
        val app=requireContext().applicationContext
        val activity=requireActivity()
        executor.execute{
            val result=runCatching{action(app)}
            activity.runOnUiThread{
                if(!isAdded||dialog?.isShowing!=true){
                    (result.getOrNull() as? File)?.delete();return@runOnUiThread
                }
                busy=false
                result.fold(onSuccess={success(it)},onFailure={
                    status=tr("Update not accepted. Check access, file integrity, version and signature.","Обновление не принято. Проверьте доступ, целостность файла, версию и подпись.")
                })
                draw()
            }
        }
    }
}
