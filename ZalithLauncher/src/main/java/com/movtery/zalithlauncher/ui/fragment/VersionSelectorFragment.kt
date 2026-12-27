package com.movtery.zalithlauncher.ui.fragment
import android.os.Bundle
import android.view.*
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.event.sticky.MinecraftVersionValueEvent
import com.movtery.zalithlauncher.ui.dotcraft.PrismNewInstanceView
import com.movtery.zalithlauncher.ui.dotcraft.PrismTable
import com.movtery.zalithlauncher.feature.version.favorites.FavoritesVersionUtils
import com.movtery.zalithlauncher.utils.ZHTools
import net.kdt.pojavlaunch.JMinecraftVersionList
import net.kdt.pojavlaunch.tasks.AsyncVersionList
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

class VersionSelectorFragment:FragmentWithAnim(){
 companion object{const val TAG="FileSelectorFragment"}
 private val importLauncher=registerForActivityResult(net.kdt.pojavlaunch.contracts.OpenDocumentWithExtension(null)){uris:List<android.net.Uri>?->uris?.firstOrNull()?.let{uri->
  val context=requireContext();val dialog=ZHTools.showTaskRunningDialog(context);com.movtery.zalithlauncher.task.Task.runTask{com.movtery.zalithlauncher.utils.file.FileTools.copyFileInBackground(context,uri,com.movtery.zalithlauncher.utils.path.PathManager.DIR_CACHE.absolutePath)}.ended(com.movtery.zalithlauncher.task.TaskExecutors.getAndroidUI()){file->file?.let{EventBus.getDefault().post(com.movtery.zalithlauncher.event.value.InstallLocalModpackEvent(com.movtery.zalithlauncher.feature.mod.modpack.install.InstallExtra(true,it.absolutePath)))}}.onThrowable{e->net.kdt.pojavlaunch.Tools.showErrorRemote(e)}.finallyTask(com.movtery.zalithlauncher.task.TaskExecutors.getAndroidUI()){dialog.dismiss()}.execute()
 }}
 private var screen:PrismNewInstanceView?=null
 private var currentType="release";private var chosen:String?=null
 private var versions:List<JMinecraftVersionList.Version> = emptyList()
 private var visible:List<JMinecraftVersionList.Version> = emptyList()
 override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View{
  val view=PrismNewInstanceView(requireContext(),object:PrismNewInstanceView.Callbacks{
   override fun filter(type:String){currentType=type;chosen=null;draw()}
   override fun refresh(){AsyncVersionList().getVersionList({EventBus.getDefault().postSticky(MinecraftVersionValueEvent(it))},true)}
   override fun select(index:Int){chosen=visible.getOrNull(index)?.id;chosen?.let{screen?.suggest(it)}}
   override fun next(name:String,group:String,loader:String){val id=chosen;if(id==null){Toast.makeText(requireContext(),screen?.ui?.tr("Select a Minecraft version","Выберите версию Minecraft"),Toast.LENGTH_SHORT).show();return};ZHTools.swapFragmentWithAnim(this@VersionSelectorFragment,InstallGameFragment::class.java,InstallGameFragment.TAG,Bundle().apply{putString(InstallGameFragment.BUNDLE_MC_VERSION,id);putString("dotcraft_name",name);putString("dotcraft_group",group);putString("dotcraft_loader",loader)})}
   override fun cancel(){forceBack()}
   override fun importPack(){if(!isTaskRunning())importLauncher.launch(null)}
   override fun modpacks(){ZHTools.swapFragmentWithAnim(this@VersionSelectorFragment,DownloadFragment::class.java,DownloadFragment.TAG,Bundle().apply{putInt("dotcraft_download_page",1);putString("dotcraft_provider","MODRINTH")})}
   override fun curseforge(){val open={ZHTools.swapFragmentWithAnim(this@VersionSelectorFragment,DownloadFragment::class.java,DownloadFragment.TAG,Bundle().apply{putInt("dotcraft_download_page",1);putString("dotcraft_provider","CURSEFORGE")});Unit};if(com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeCredentials.isConfigured())open()else com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeUi.chooseWithoutKey(requireContext()){if(isAdded)open()}}
   override fun help(){com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setMessage(screen?.ui?.tr("Select Minecraft and a loader, then choose its version in the next step.","Выберите Minecraft и загрузчик, затем версию загрузчика.")).setPositiveButton(android.R.string.ok,null).show()}
  },runCatching{FavoritesVersionUtils.getFavoritesStructure().keys.toList()}.getOrDefault(emptyList()))
  screen=view;draw();return view
 }
 override fun onStart(){super.onStart();EventBus.getDefault().register(this);if(versions.isEmpty())AsyncVersionList().getVersionList({EventBus.getDefault().postSticky(MinecraftVersionValueEvent(it))},false)}
 override fun onStop(){EventBus.getDefault().unregister(this);super.onStop()}
 @Subscribe(sticky=true,threadMode=ThreadMode.MAIN) fun update(e:MinecraftVersionValueEvent){versions=e.list?.versions?.toList().orEmpty();draw()}
 private fun draw(){visible=versions.filter{it.type==currentType};if(visible.none{it.id==chosen})chosen=visible.firstOrNull()?.id;screen?.setVersions(visible.map{PrismTable.Row(listOf(it.id.orEmpty(),it.releaseTime?.take(10).orEmpty(),it.type.orEmpty()))},visible.indexOfFirst{it.id==chosen});chosen?.let{screen?.suggest(it)}}
 override fun onDestroyView(){screen=null;super.onDestroyView()}
 override fun slideIn(animPlayer:AnimPlayer){};override fun slideOut(animPlayer:AnimPlayer){}
}
