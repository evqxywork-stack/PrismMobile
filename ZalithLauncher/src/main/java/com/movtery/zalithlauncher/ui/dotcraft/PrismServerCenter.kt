package com.movtery.zalithlauncher.ui.dotcraft

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.event.single.LaunchGameEvent
import com.movtery.zalithlauncher.feature.server.*
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.world.WorldArchives
import net.kdt.pojavlaunch.Tools
import org.greenrobot.eventbus.EventBus
import java.security.MessageDigest

/** Real per-instance Minecraft server catalog. Network work only starts after the Ping button. */
object PrismServerCenter {
    fun attach(fragment:Fragment,root:PrismWindow,version:Version,isBusy:()->Boolean,isCurrent:()->Boolean) {
        Page(fragment,root,version,isBusy,isCurrent).open()
    }
    private class Page(val fragment:Fragment,val root:PrismWindow,val version:Version,
                       val busy:()->Boolean,val current:()->Boolean) {
        val ctx=fragment.requireContext()
        val ui=DesktopUi(ctx)
        val handler=Handler(Looper.getMainLooper())
        val prefs=ctx.getSharedPreferences("prism_server_favorites",Context.MODE_PRIVATE)
        val game=version.getGameDir()
        val instanceKey=MessageDigest.getInstance("SHA-256")
            .digest(version.getVersionPath().absolutePath.toByteArray(Charsets.UTF_8))
            .joinToString(""){"%02x".format(it.toInt() and 255)}
        val favorites=prefs.getStringSet(instanceKey,emptySet()).orEmpty().toMutableSet()
        var model:ServerCatalog.Model?=null
        var rows=emptyList<ServerCatalog.Entry>()
        var selected:ServerCatalog.Entry?=null
        var selectedIndex=-1
        var loading=false
        var pinging=false
        var detail=""
        val statuses=mutableMapOf<String,ServerStatus.Result?>()
        val pingRequested=mutableSetOf<String>()
        val table=PrismInstanceTable(ctx,listOf(tr("Name","Название"),tr("Address","Адрес"),tr("Online","Онлайн"),tr("Ping","Пинг")),
            listOf(1.6f,1.9f,1.1f,1f),tr("No saved servers. Add a Java server here or in Minecraft.","Нет серверов. Добавьте сервер Java здесь или в Minecraft."),
            R.drawable.dc_prism_server){i->selectedIndex=i;selected=rows.getOrNull(i);actions()}
        fun tr(a:String,b:String)=ui.tr(a,b)
        fun alive()=fragment.isAdded&&current()
        fun key(e:ServerCatalog.Entry)=runCatching{ServerAddress.parse(e.address).key}.getOrDefault(e.address)
        fun valid(e:ServerCatalog.Entry?)=e!=null&&runCatching{ServerAddress.parse(e.address)}.isSuccess
        fun error(message:String){
            if(alive())PrismAlertDialog.Builder(ctx).setTitle(tr("Server center","Центр серверов"))
                .setMessage(message).setPositiveButton(android.R.string.ok,null).show()
        }
        fun open(){
            root.useView(table)
            reload()
        }
        fun reload(preferred:String?=selected?.let(::key)) {
            if(loading)return
            loading=true;detail=tr("Reading local server list…","Чтение локального списка…")
            redraw();actions()
            Thread{
                val result=runCatching{ServerCatalog.load(game)}
                handler.post {
                    if(!alive())return@post
                    loading=false
                    result.onSuccess{
                        model=it;selected=it.entries.firstOrNull{entry->!entry.hidden&&key(entry)==preferred}
                        detail=if(version.isIsolation())tr("Local list • ping only on request","Локальный список • пинг по запросу")
                        else tr("Shared game folder • editing unavailable","Общая папка игры • изменение недоступно")
                    }.onFailure{
                        model=null;selected=null
                        detail=tr("Could not read servers.dat; no changes made","Не удалось прочитать servers.dat; файл не изменён")
                    }
                    redraw();actions()
                }
            }.apply{name="Prism server list"}.start()
        }
        fun redraw(){
            val previous=selected
            rows=model?.entries?.filterNot{it.hidden}?.sortedByDescending{key(it) in favorites}.orEmpty()
            selected=previous?.takeIf{it in rows}?:rows.firstOrNull()
            selectedIndex=rows.indexOf(selected)
            table.setRows(rows.map{entry->
                val k=key(entry);val status=statuses[k]
                val online=when{
                    status!=null->if(status.online!=null) "${status.online}/${status.max?:"?"}" else tr("Responding","Доступен")
                    k in pingRequested->tr("No reply","Нет ответа")
                    else->"—"
                }
                val time=status?.latencyMs?.let{"$it "+tr("ms","мс")} ?: "—"
                PrismTable.Row(listOf((if(k in favorites)"★ " else "")+entry.name,entry.address,online,time),icon=R.drawable.dc_prism_server)
            },selectedIndex,detail)
        }
        fun actions(){
            if(!alive())return
            root.actions.removeAllViews()
            val e=selected
            val available=e!=null&&!loading
            val writable=version.isIsolation()&&model!=null&&!loading&&!busy()
            root.action(tr("Join server","Войти на сервер"),available&&valid(e)&&!busy()){launch(e!!)}
            root.action(tr("Check ping","Проверить пинг"),available&&valid(e)&&!pinging){ping(e!!)}
            root.action(tr("Server details","Сведения"),available){showDetails(e!!)}
            root.action(if(e!=null&&key(e) in favorites)tr("Unfavorite","Убрать из избранного")else tr("Favorite","В избранное"),available&&valid(e)){
                val k=key(e!!)
                if(k in favorites)favorites.remove(k)
                else if(favorites.size<500)favorites.add(k)
                else { error(tr("Favorites limit reached.","Достигнут лимит избранного."));return@action }
                prefs.edit().putStringSet(instanceKey,favorites.toSet()).apply()
                redraw();actions()
            }
            ui.rule(root.actions)
            root.action(tr("Add server","Добавить сервер"),writable){edit(null)}
            root.action(tr("Edit server","Изменить"),writable&&available){edit(e)}
            root.action(tr("Remove server","Удалить"),writable&&available){
                PrismAlertDialog.Builder(ctx).setTitle(tr("Remove saved server?","Удалить сервер из списка?"))
                    .setMessage(e!!.name+"\n"+e.address)
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok){_,_->mutate(null){it.remove(e)}}.show()
            }
            ui.rule(root.actions)
            root.action(tr("Copy address","Копировать адрес"),available){
                ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(e!!.name,e.address))
                Toast.makeText(ctx,tr("Address copied","Адрес скопирован"),Toast.LENGTH_SHORT).show()
            }
            root.action(tr("Reload list","Обновить список"),!loading){reload()}
        }
        fun edit(entry:ServerCatalog.Entry?) {
            val content=ui.col().apply{setPadding(ui.dp(10),ui.dp(4),ui.dp(10),ui.dp(6))}
            val name=ui.edit(tr("Server name","Название сервера"),entry?.name.orEmpty())
            val address=ui.edit("play.example.org:25565",entry?.address.orEmpty())
            content.addView(ui.text(tr("Name","Название")))
            content.addView(name,LinearLayout.LayoutParams(-1,ui.dp(42)))
            content.addView(ui.text(tr("Java server address","Адрес Java-сервера")))
            content.addView(address,LinearLayout.LayoutParams(-1,ui.dp(42)))
            val dialog=PrismAlertDialog.Builder(ctx).setTitle(if(entry==null)tr("Add server","Добавить сервер")else tr("Edit server","Изменить сервер"))
                .setView(content).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Save","Сохранить"),null).create()
            dialog.setOnShowListener{
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val parsed=runCatching{ServerAddress.parse(address.text.toString())}.getOrNull()
                    if(parsed==null){address.error=tr("Invalid address or port","Неверный адрес или порт");return@setOnClickListener}
                    val label=name.text.toString().trim()
                    if(label.length !in 1..250||label.any{it.isISOControl()}){name.error=tr("Invalid name","Неверное название");return@setOnClickListener}
                    dialog.dismiss()
                    mutate(parsed.key){m->if(entry==null)m.add(label,parsed.external)else m.edit(entry,label,parsed.external)}
                }
            }
            dialog.show()
        }
        fun mutate(preferred:String?,update:(ServerCatalog.Model)->ServerCatalog.Model) {
            val original=model?:return
            if(!version.isIsolation()||busy()||loading){
                error(tr("Close Minecraft and wait for tasks to finish.","Закройте Minecraft и дождитесь завершения операций."));return
            }
            loading=true;actions()
            Thread{
                val result=runCatching{
                    WorldArchives.requireGameStopped(ctx)
                    val modified=update(original)
                    WorldArchives.requireGameStopped(ctx)
                    ServerCatalog.save(game,modified)
                }
                handler.post {
                    if(!alive())return@post
                    loading=false
                    result.onFailure{error(tr("Change refused. Close Minecraft, reload the list and try again. No existing records were discarded.","Изменение не выполнено. Закройте Minecraft, обновите список и повторите. Существующие записи не удалены."))}
                    reload(preferred)
                }
            }.apply{name="Prism server mutation"}.start()
        }
        fun ping(e:ServerCatalog.Entry) {
            val address=runCatching{ServerAddress.parse(e.address)}.getOrNull()?:return
            if(pinging)return
            pinging=true
            detail=tr("Checking ${e.name}…","Проверка ${e.name}…")
            redraw();actions()
            Thread{
                val result=runCatching{ServerStatus.ping(address,runCatching{ServerSrv.resolve(address)}.getOrNull())}
                handler.post {
                    if(!alive())return@post
                    pinging=false;pingRequested+=address.key;statuses[address.key]=result.getOrNull()
                    detail=if(result.isSuccess)tr("Server response received","Ответ сервера получен")
                    else tr("No response; check port, connection and server","Нет ответа; проверьте порт, соединение и сервер")
                    redraw();actions()
                }
            }.apply{name="Prism Java server ping"}.start()
        }
        fun showDetails(e:ServerCatalog.Entry){
            val result=statuses[key(e)]
            val status=when{
                result!=null->listOfNotNull(result.version?.let{tr("Server version: ","Версия сервера: ")+it},
                    result.online?.let{tr("Players: ","Игроки: ")+it+" / "+(result.max?:"?")},
                    result.latencyMs?.let{tr("Ping: ","Пинг: ")+it+tr(" ms"," мс")}).joinToString("\n").ifBlank{tr("Server responded","Сервер ответил")}
                key(e) in pingRequested->tr("No reply; this does not prove the server is offline.","Нет ответа; это не доказывает, что сервер выключен.")
                else->tr("Availability was not checked.","Доступность не проверялась.")
            }
            PrismAlertDialog.Builder(ctx).setTitle(e.name).setMessage(e.address+"\n\n"+status)
                .setPositiveButton(android.R.string.ok,null).show()
        }
        fun launch(e:ServerCatalog.Entry) {
            if(busy()||!alive())return
            if(runCatching{WorldArchives.requireGameStopped(ctx)}.isFailure){
                error(tr("Close Minecraft before joining a server.","Закройте Minecraft перед входом на сервер."));return
            }
            val address=runCatching{ServerAddress.parse(e.address)}.getOrNull()?:return
            val base=version.getVersionInfo()?.minecraftVersion?:runCatching{Tools.getVersionInfo(version)}.getOrNull()?.let{it.inheritsFrom?:it.id}
            if(ServerLaunchArgs.mode(base)==null){
                error(tr("Direct launch is not verified for this Minecraft version. Copy the address and join through Minecraft multiplayer.","Быстрый вход для этой версии не подтверждён. Скопируйте адрес и войдите через сетевую игру Minecraft."));return
            }
            PrismAlertDialog.Builder(ctx).setTitle(tr("Join server?","Войти на сервер?"))
                .setMessage(version.getVersionName()+"\n"+e.name+"\n"+address.external)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Join","Войти")){_,_->
                    if(!busy()&&alive())EventBus.getDefault().post(LaunchGameEvent(address.external,version.getVersionPath().absolutePath))
                }.show()
        }
    }
}
