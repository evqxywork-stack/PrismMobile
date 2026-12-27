package com.movtery.zalithlauncher.ui.fragment
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.event.value.DownloadPageEvent
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.NovaWorkspaceNav
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.BG
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.PANEL
import com.movtery.zalithlauncher.ui.fragment.download.resource.*
import org.greenrobot.eventbus.EventBus

/** Own desktop-style download category navigation; backend providers and result lists remain Zalith. */
class DownloadFragment:FragmentWithAnim(){
 companion object{const val TAG="DownloadFragment"}
 private lateinit var ui:DesktopUi;private var nav:LinearLayout?=null;private var pager:ViewPager2?=null;private var active=0;private var window:PrismWindow?=null
 private fun tr(a:String,b:String)=ui.tr(a,b)
 override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View{ui=DesktopUi(requireContext());active=arguments?.getInt("dotcraft_download_page",0)?:0;val root=PrismWindow(requireContext(),tr("Download content — Prism Mobile","Загрузка контента — Prism Mobile"),true,false){forceBack()};window=root;root.navRatio=if(ui.nova).18f else .15f;nav=root.navigation;if(ui.nova){root.workspace("catalog"){id->when(id){"catalog"->pager?.setCurrentItem(0,false);"resourcepacks"->pager?.setCurrentItem(2,false);"shaders"->pager?.setCurrentItem(4,false);else->NovaWorkspaceNav.navigate(this,id)}};root.settingsNavigation();root.hideFooter()}else root.bottom({com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setMessage(tr("Choose a category, provider and Minecraft version to find compatible content.","Выберите тип ресурса, источник и версию Minecraft.")).setPositiveButton(android.R.string.ok,null).show()},listOf(tr("Close","Закрыть") to {forceBack()}));pager=ViewPager2(requireContext()).apply{id=R.id.download_viewpager;adapter=object:FragmentStateAdapter(this@DownloadFragment.requireActivity()){override fun getItemCount()=5;override fun createFragment(i:Int):Fragment=when(i){1->ModPackDownloadFragment(this@DownloadFragment);2->ResourcePackDownloadFragment(this@DownloadFragment);3->WorldDownloadFragment(this@DownloadFragment);4->ShaderPackDownloadFragment(this@DownloadFragment);else->ModDownloadFragment(this@DownloadFragment)}};isUserInputEnabled=false;offscreenPageLimit=1;registerOnPageChangeCallback(object:ViewPager2.OnPageChangeCallback(){override fun onPageSelected(position:Int){active=position;draw();EventBus.getDefault().post(DownloadPageEvent.PageSwapEvent(position,DownloadPageEvent.PageSwapEvent.IN))}})};root.useView(pager!!);pager?.setCurrentItem(arguments?.getInt("dotcraft_download_page",0)?:0,false);draw();return root}
 private fun draw(){val n=nav?:return;val root=window?:return;n.removeAllViews();val labels=listOf(tr("Mods","Моды"),tr("Modpacks","Модпаки"),tr("Resource packs","Ресурспаки"),tr("Worlds","Миры"),tr("Shaders","Шейдеры"));val icons=listOf(R.drawable.dc_prism_loadermods,R.drawable.dc_prism_centralmods,R.drawable.dc_prism_resourcepacks,R.drawable.dc_prism_worlds,R.drawable.dc_prism_shaderpacks);labels.forEachIndexed{i,label->root.nav(label,icons[i],i==active){pager?.setCurrentItem(i,false)}};root.heading(labels[active],icons[active]);if(ui.nova)root.workspaceSelected(when(active){2->"resourcepacks";4->"shaders";else->"catalog"});if(ui.nova)root.categoryMenu(labels[active],labels.mapIndexed{i,label->com.movtery.zalithlauncher.ui.dotcraft.PrismMenu.Item(label,icons[i],selected=active==i){pager?.setCurrentItem(i,false)}})}
 override fun slideIn(animPlayer:AnimPlayer){};override fun slideOut(animPlayer:AnimPlayer){EventBus.getDefault().post(DownloadPageEvent.PageSwapEvent(active,DownloadPageEvent.PageSwapEvent.OUT))};override fun onDestroyView(){EventBus.getDefault().post(DownloadPageEvent.PageDestroyEvent());nav=null;pager=null;window=null;super.onDestroyView()}
}
