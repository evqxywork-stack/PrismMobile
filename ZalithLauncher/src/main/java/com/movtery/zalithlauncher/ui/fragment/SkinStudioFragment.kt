package com.movtery.zalithlauncher.ui.fragment

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.accounts.AccountsManager
import com.movtery.zalithlauncher.feature.skins.*
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import com.movtery.zalithlauncher.ui.dotcraft.SkinStudioView
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.NovaWorkspaceNav
import com.movtery.zalithlauncher.utils.path.PathManager
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/** Offline skin editing. Account cache is input-only; no Microsoft texture upload or account mutation. */
class SkinStudioFragment:FragmentWithAnim(),SkinStudioView.Actions{
    companion object{
        const val TAG="PrismSkinStudio"
        const val ARG_ACCOUNT="account"
    }
    private lateinit var document:SkinDocument
    private lateinit var state:SkinEditState
    private lateinit var files:SkinLibrary
    private var screen:SkinStudioView?=null
    private var pendingExport:IntArray?=null
    private var busy=false
    private val worker=Executors.newSingleThreadExecutor()
    private val main=Handler(Looper.getMainLooper())
    private fun tr(en:String,ru:String)=if(context?.resources?.configuration?.locales?.get(0)?.language=="ru")ru else en
    private fun toast(value:String){context?.let{Toast.makeText(it,value,Toast.LENGTH_SHORT).show()}}
    private val importPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&isAdded){
            val resolver=requireContext().applicationContext.contentResolver
            work(tr("Import failed: choose a 64×64 or 64×32 PNG.","Не удалось импортировать: выбери PNG 64×64 или 64×32."),{
                SkinPng.decode(resolver.openInputStream(uri)?:throw IOException("Cannot open PNG"))
            }){(pixels,legacy)->replace(pixels,if(legacy)SkinModel.CLASSIC else state.model);toast(tr("Skin imported","Скин импортирован"))}
        }
    }
    private val exportPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri->
        val pixels=pendingExport;pendingExport=null
        if(uri!=null&&pixels!=null&&isAdded){
            val resolver=requireContext().applicationContext.contentResolver
            work(tr("Could not export PNG","Не удалось экспортировать PNG"),{
                (resolver.openOutputStream(uri,"w")?:throw IOException("Cannot open destination")).use{SkinPng.encode(pixels,it)}
            }){toast(tr("PNG exported","PNG экспортирован"))}
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        files=SkinLibrary(File(requireContext().applicationContext.filesDir,"skin_studio"))
        val draft=files.loadDraft()
        val restored=savedInstanceState?.getIntArray("pixels")?.takeIf{it.size==4096}
        val model=SkinModel.entries.getOrNull(savedInstanceState?.getInt("model",-1)?:-1)?:draft?.model?:SkinModel.CLASSIC
        document=SkinDocument(restored?:draft?.pixels?:SkinLayout.blank(model))
        state=SkinEditState(model=model)
        savedInstanceState?.let{b->
            state.part=SkinPart.entries.getOrNull(b.getInt("part"))?:SkinPart.HEAD
            state.face=SkinFace.entries.getOrNull(b.getInt("face"))?:SkinFace.FRONT
            state.layer=SkinLayer.entries.getOrNull(b.getInt("layer"))?:SkinLayer.BASE
            state.tool=SkinTool.entries.getOrNull(b.getInt("tool"))?:SkinTool.BRUSH
            state.color=b.getInt("color",state.color);state.size=b.getInt("size",1).coerceIn(1,5)
            state.mirror=b.getBoolean("mirror");state.outerVisible=b.getBoolean("outer",true)
            state.paint3D=b.getBoolean("paint3d");state.atlas=b.getBoolean("atlas")
            state.yaw=b.getFloat("yaw",25f);state.pitch=b.getFloat("pitch",-10f);state.zoom=b.getFloat("zoom",1f)
            pendingExport=b.getIntArray("pending")?.takeIf{it.size==4096}
        }
    }
    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,savedInstanceState:Bundle?):View {
        val ui=DesktopUi(requireContext())
        val editor=SkinStudioView(requireContext(),document,state,this,workspace=ui.nova).also{screen=it;it.setBusy(busy)}
        if(!ui.nova)return editor
        return PrismWindow(requireContext(),tr("Skin Studio","Студия скинов"),true,false){close()}.apply{
            workspace("next_skin"){if(it!="next_skin")NovaWorkspaceNav.navigate(this@SkinStudioFragment,it)}
            heading(tr("Skin Studio","Студия скинов"));useView(editor);hideFooter()
        }
    }
    override fun onSaveInstanceState(outState:Bundle){
        screen?.finishStroke();outState.putIntArray("pixels",document.pixels());outState.putInt("model",state.model.ordinal)
        outState.putInt("part",state.part.ordinal);outState.putInt("face",state.face.ordinal);outState.putInt("layer",state.layer.ordinal)
        outState.putInt("tool",state.tool.ordinal);outState.putInt("color",state.color);outState.putInt("size",state.size)
        outState.putBoolean("mirror",state.mirror);outState.putBoolean("outer",state.outerVisible);outState.putBoolean("paint3d",state.paint3D);outState.putBoolean("atlas",state.atlas)
        outState.putFloat("yaw",state.yaw);outState.putFloat("pitch",state.pitch);outState.putFloat("zoom",state.zoom)
        pendingExport?.let{outState.putIntArray("pending",it)}
        super.onSaveInstanceState(outState)
    }
    private fun saveDraft(showFailure:Boolean=false):Boolean{
        screen?.finishStroke()
        val result=runCatching{files.saveDraft(document.pixels(),state.model)}
        if(showFailure&&result.isFailure)toast(tr("Could not save draft; export the PNG first.","Не удалось сохранить черновик; сначала экспортируй PNG."))
        return result.isSuccess
    }
    override fun onPause(){saveDraft();super.onPause()}
    override fun onDestroyView(){screen?.finishStroke();screen=null;super.onDestroyView()}
    override fun onDestroy(){worker.shutdown();super.onDestroy()}
    override fun onBackPressed():Boolean {
        if(busy){toast(tr("Please wait for the file operation","Дождись завершения операции"));return false}
        return saveDraft(true)
    }
    override fun close(){if(onBackPressed())forceBack()}
    private fun <T> work(error:String,task:()->T,success:(T)->Unit){
        if(busy)return
        busy=true;screen?.setBusy(true)
        worker.execute{
            val result=runCatching(task)
            main.post{
                busy=false;if(!isAdded||isRemoving)return@post
                screen?.setBusy(false)
                result.onSuccess(success).onFailure{toast(error)}
            }
        }
    }
    private fun replace(pixels:IntArray,model:SkinModel){
        document.replace(pixels,false);state.model=model;state.part=SkinPart.HEAD;state.face=SkinFace.FRONT;state.layer=SkinLayer.BASE
        state.atlas=false;state.outerVisible=true;screen?.refresh();saveDraft()
    }
    private fun confirmReplace(action:()->Unit){
        if(busy)return
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Replace current draft?","Заменить текущий черновик?"))
            .setMessage(tr("Save a copy first if you want to keep this draft. Saved skins and accounts will not be changed.","Чтобы сохранить этот черновик, сначала сохрани копию. Сохранённые скины и аккаунты не изменятся."))
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(tr("Save copy","Сохранить копию")){_,_->save()}
            .setPositiveButton(tr("Replace","Заменить")){_,_->action()}.show()
    }
    override fun createNew(){
        confirmReplace{
            val choices=arrayOf(tr("Blank classic","Пустой классический"),tr("Blank slim","Пустой с тонкими руками"),tr("Bundled Steve template","Встроенный шаблон Стива"))
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("New skin","Новый скин")).setItems(choices){_,i->
                if(i==2){
                    val assets=requireContext().applicationContext.assets
                    work(tr("Template unavailable","Шаблон недоступен"),{SkinPng.decode(assets.open("steve.png"))}){(pixels,_)->replace(pixels,SkinModel.CLASSIC)}
                }else{val model=if(i==1)SkinModel.SLIM else SkinModel.CLASSIC;replace(SkinLayout.blank(model),model)}
            }.setNegativeButton(android.R.string.cancel,null).show()
        }
    }
    override fun importPng(){confirmReplace{runCatching{importPicker.launch(arrayOf("image/png"))}.onFailure{toast(tr("File picker unavailable","Выбор файлов недоступен"))}}}
    override fun library(){
        if(busy)return
        work(tr("Could not open skin library","Не удалось открыть библиотеку скинов"),{files.list()}){list->
            if(list.isEmpty()){toast(tr("No saved skins yet. Save a copy first.","Нет сохранённых скинов. Сначала сохрани копию."));return@work}
            val names=list.map{it.name+(if(it.model==SkinModel.SLIM) " • "+tr("Slim","Тонкие руки") else "")}.toTypedArray()
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("My skins","Мои скины")).setItems(names){_,i->
                val skin=list.getOrNull(i)?:return@setItems
                confirmReplace{work(tr("Could not read the skin","Не удалось прочитать скин"),{files.open(skin)}){data->replace(data.pixels,data.model)}}
            }.setNegativeButton(android.R.string.cancel,null).show()
        }
    }
    override fun save(){
        if(busy)return
        val ui=DesktopUi(requireContext())
        val field=ui.edit(tr("Skin name","Название скина"),"Prism Skin")
        val box=ui.col().apply{setPadding(ui.dp(13),ui.dp(8),ui.dp(13),ui.dp(8));addView(ui.text(tr("A separate PNG copy is saved in My skins.","Отдельная копия PNG будет сохранена в «Мои скины».")));addView(field)}
        val dialog=PrismAlertDialog.Builder(requireContext()).setTitle(tr("Save skin copy","Сохранить копию скина")).setView(box).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).create()
        dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val name=field.text.toString().trim().removeSuffix(".png").trim()
            if(name.length !in 1..48||!name.matches(Regex("[\\p{L}\\p{N} _.-]+"))||name.startsWith(".")){
                field.error=tr("Use 1–48 letters, digits, spaces, dots, underscores or hyphens","Используй 1–48 букв, цифр, пробелов, точек, подчёркиваний или дефисов");return@setOnClickListener
            }
            val pixels=document.pixels();val model=state.model;dialog.dismiss()
            work(tr("Could not save skin","Не удалось сохранить скин"),{files.save(name,pixels,model)}){skin->toast(tr("Saved: ","Сохранено: ")+skin.name+".png");saveDraft()}
        }}
        dialog.show()
    }
    override fun export(){
        if(busy)return
        screen?.finishStroke();pendingExport=document.pixels()
        runCatching{exportPicker.launch("Prism-Skin-${state.model.name.lowercase()}.png")}.onFailure{pendingExport=null;toast(tr("File picker unavailable","Выбор файлов недоступен"))}
    }
    override fun account(){
        if(busy)return
        val selected=arguments?.getString(ARG_ACCOUNT)
        val account=if(selected==null)AccountsManager.currentAccount else AccountsManager.allAccounts.firstOrNull{it.uniqueUUID==selected}
        val uuid=account?.uniqueUUID?.takeIf{runCatching{UUID.fromString(it).toString()==it}.getOrDefault(false)}
        val file=uuid?.let{runCatching{File(PathManager.DIR_USER_SKIN,"$it.png")}.getOrNull()}
        if(file==null||!file.isFile){toast(tr("No cached account skin. Import a PNG instead.","Нет локального скина аккаунта. Импортируй PNG."));return}
        confirmReplace{
            work(tr("Cached skin could not be read","Не удалось прочитать локальный скин"),{SkinPng.decode(file.inputStream())}){(pixels,legacy)->replace(pixels,if(legacy)SkinModel.CLASSIC else state.model)}
        }
    }
    override fun help(){
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Skin Studio","Студия скинов")).setMessage(tr(
            "Rotate the 3D model by dragging, pinch to zoom, or switch to 3D paint. Tap a face to select it in the 2D editor. In Atlas mode tap a texture face to jump to it. Choose Classic or Slim arms to match the skin. Edit Base and Outer layers separately; transparent pixels on the base layer may be treated as opaque by Minecraft. Mirror reflects within the current texture face. Undo works per stroke. Drafts are saved locally; Save copy creates a separate skin, Export creates a 64×64 PNG. Cached account skins are read-only sources. The editor never uploads a skin to Microsoft or changes the live in-game player skin.",
            "Вращай 3D-модель пальцем, масштабируй двумя пальцами или включи рисование в 3D. Нажми на грань для выбора в 2D-редакторе. В режиме «Развёртка» нажми на участок текстуры для перехода к грани. Выбери классические или тонкие руки. Рисуй отдельно на основном и внешнем слое; прозрачные пиксели основы Minecraft может отображать непрозрачными. Зеркало отражает внутри выбранной грани. Отмена работает по мазкам. Черновики сохраняются локально, «Сохранить копию» создаёт отдельный скин, «Экспорт PNG» сохраняет 64×64. Скин аккаунта используется только как копия. Редактор ничего не загружает в Microsoft и не меняет скин в игре."
        )).setPositiveButton(android.R.string.ok,null).show()
    }
    override fun slideIn(animPlayer:com.movtery.anim.AnimPlayer) = Unit
    override fun slideOut(animPlayer:com.movtery.anim.AnimPlayer) = Unit
}
