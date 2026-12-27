package com.movtery.zalithlauncher.ui.fragment

import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.event.single.AccountUpdateEvent
import com.movtery.zalithlauncher.feature.accounts.AccountUtils
import com.movtery.zalithlauncher.feature.accounts.AccountsManager
import com.movtery.zalithlauncher.feature.accounts.LocalAccountUtils
import com.movtery.zalithlauncher.event.value.LocalLoginEvent
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.PrismTable
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.BG
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.PANEL
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.Companion.TEXT
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.path.PathManager
import net.kdt.pojavlaunch.fragments.MicrosoftLoginFragment
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode
import java.io.File

/** Account manager UI; authentication itself remains the Zalith/Microsoft implementation. */
class AccountFragment:FragmentWithAnim(){
 companion object{const val TAG="AccountFragment"}
 private lateinit var ui:DesktopUi;private var window:PrismWindow?=null
 private var selected:String?=null
 private var accountScrollY=0
 private fun tr(a:String,b:String)=ui.tr(a,b)
 override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View{
  ui=DesktopUi(requireContext());val root=PrismWindow(requireContext(),tr("Settings — Accounts","Настройки — Аккаунты"),true,true){forceBack()};root.navRatio=.19f;root.actionsRatio=if(ui.modern).19f else .112f;root.helpAtRight=true;root.actions.setPadding(0,ui.dp(if(ui.modern)10 else 36),0,0);window=root
  val nav=listOf(tr("Launcher","Лаунчер") to R.drawable.prism_mobile_mark,"Minecraft" to R.drawable.dc_prism_minecraft,"Java" to R.drawable.dc_prism_java,tr("Language","Язык") to R.drawable.dc_prism_language,tr("Video","Графика") to R.drawable.dc_prism_settings,tr("Controls","Управление") to R.drawable.dc_prism_instance_settings,tr("Accounts","Аккаунты") to R.drawable.dc_prism_accounts,tr("Experimental","Экспериментальные") to R.drawable.dc_prism_about)
  fun jump(i:Int){ZHTools.swapFragmentWithAnim(this,SettingsFragment::class.java,SettingsFragment.TAG,Bundle().apply{putInt("dotcraft_settings_page",i)})}
  for(i in nav.indices)root.nav(nav[i].first,nav[i].second,i==6){if(i!=6)jump(i)}
  root.heading(tr("Accounts","Аккаунты"),R.drawable.dc_prism_accounts);root.tableBody();root.bottom({com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setMessage(tr("Add a Microsoft account that owns Minecraft Java Edition.","Добавьте учётную запись Microsoft с Minecraft Java Edition.")).setPositiveButton(android.R.string.ok,null).show()},listOf(tr("Close","Закрыть") to {forceBack()}));render();return root
 }
 private fun addLocal(){
  fun nameDialog(){val name=ui.edit(tr("Profile name","Имя профиля"));val dialog=com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Offline profile","Локальный профиль")).setView(name).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).create();dialog.setOnShowListener{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{val value=name.text.toString().trim();if(!value.matches(Regex("[A-Za-z0-9_]{3,16}"))){name.error=tr("3–16 letters, numbers or underscore","3–16 латинских букв, цифр или подчёркиваний")}else{EventBus.getDefault().post(LocalLoginEvent(value));dialog.dismiss()}}};dialog.show()}
  LocalAccountUtils.checkUsageAllowed(object:LocalAccountUtils.CheckResultListener{override fun onUsageAllowed(){nameDialog()};override fun onUsageDenied(){LocalAccountUtils.openDialog(requireActivity(),com.movtery.zalithlauncher.ui.dialog.TipDialog.OnConfirmClickListener{checked->LocalAccountUtils.saveReminders(checked);nameDialog()},getString(R.string.account_no_microsoft_account_local)+getString(R.string.account_purchase_minecraft_account_tip),R.string.account_no_microsoft_account_continue)}})
 }
 private fun render(){val root=window?:return;val accounts=AccountsManager.allAccounts;val current=AccountsManager.currentAccount;val checked=accounts.indexOfFirst{it.uniqueUUID==(selected?:current?.uniqueUUID)}
  val table=PrismTable(requireContext(),listOf(tr("Username","Имя"),tr("Type","Тип"),tr("Status","Статус")),listOf(3.1f,2f,1.6f)){i->selected=accounts.getOrNull(i)?.uniqueUUID;render()};table.setFilterVisible(false);table.rowHeight=39;table.setRows(accounts.map{a->PrismTable.Row(listOf(a.username,AccountUtils.getAccountTypeName(requireContext(),a),if(a.uniqueUUID==current?.uniqueUUID)tr("Default","Активен") else tr("Saved","Сохранён")),null,if(a.uniqueUUID==current?.uniqueUUID)R.drawable.dc_prism_status_good else R.drawable.dc_prism_accounts)},checked)
  val summary=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(if(ui.modern)14 else 7),ui.dp(if(ui.modern)12 else 4),ui.dp(if(ui.modern)14 else 7),ui.dp(if(ui.modern)12 else 4));background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,14)else ui.box(DesktopUi.PANEL,DesktopUi.EDGE,2)}
  summary.addView(ImageView(requireContext()).apply{setImageResource(R.drawable.dc_prism_accounts);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(ui.dp(if(ui.modern)36 else 24),ui.dp(if(ui.modern)36 else 24)).apply{marginEnd=ui.dp(8)})
  summary.addView(ui.text(if(current!=null)tr("Active account: ","Активный аккаунт: ")+current.username else tr("No active account","Нет активного аккаунта"),13,DesktopUi.TEXT,true),LinearLayout.LayoutParams(0,-2,1f))
  // No online-status claim: the account is only saved until authenticated.
  summary.addView(ui.text(accounts.size.toString(),12,DesktopUi.MUTED),LinearLayout.LayoutParams(-2,-2))
  root.installHeader(ui.col().apply{addView(summary,LinearLayout.LayoutParams(-1,-2))})
  val area=FrameLayout(requireContext())
  if(ui.modern){
      val cards=ui.col().apply{setPadding(ui.dp(4),ui.dp(4),ui.dp(4),ui.dp(6))}
      val scroll=ScrollView(requireContext()).apply{addView(cards,FrameLayout.LayoutParams(-1,-2));clipToPadding=false}
      area.addView(scroll,FrameLayout.LayoutParams(-1,-1))
      accounts.forEachIndexed{i,a->
          val active=a.uniqueUUID==current?.uniqueUUID
          val chosen=i==checked
          val fill=if(chosen)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_SURFACE
          val row=ui.row().apply{
              minimumHeight=ui.dp(76);gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(12),ui.dp(10),ui.dp(10),ui.dp(10))
              background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20FFFFFF),
                  ui.modernBox(fill,14,if(chosen)DesktopUi.BLUE else fill),null)
          }
          row.addView(ImageView(requireContext()).apply{
              scaleType=ImageView.ScaleType.CENTER_INSIDE;setImageResource(if(active)R.drawable.dc_prism_status_good else R.drawable.dc_prism_accounts)
              background=ui.modernBox(DesktopUi.MODERN_BG,12);setPadding(ui.dp(9),ui.dp(9),ui.dp(9),ui.dp(9))
          },LinearLayout.LayoutParams(ui.dp(48),ui.dp(48)).apply{marginEnd=ui.dp(11)})
          val labels=ui.col()
          labels.addView(ui.text(a.username,15,DesktopUi.TEXT,true).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END})
          val type=AccountUtils.getAccountTypeName(requireContext(),a)
          labels.addView(ui.text(type+" • "+(if(active)tr("Default account","Активный аккаунт")else tr("Saved account","Сохранён")),12,if(active)DesktopUi.GREEN else DesktopUi.MUTED).apply{setPadding(0,ui.dp(4),0,0)})
          row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
          row.addView(ui.text(if(chosen)"✓" else "›",20,if(chosen)DesktopUi.BLUE else DesktopUi.MUTED).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(ui.dp(30),ui.dp(38)))
          row.contentDescription=a.username
          androidx.core.view.ViewCompat.setStateDescription(row,type+" · "+(if(active)tr("Active","Активен")else tr("Saved","Сохранён")))
          row.isSelected=chosen;row.isFocusable=true;row.setOnClickListener{accountScrollY=scroll.scrollY;selected=a.uniqueUUID;render()}
          cards.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(6)})
      }
      scroll.post{scroll.scrollTo(0,accountScrollY)}
  }else area.addView(table,FrameLayout.LayoutParams(-1,-1))
  if(accounts.isEmpty()){
      val welcome=ui.col().apply{gravity=Gravity.CENTER;setPadding(ui.dp(9),ui.dp(8),ui.dp(9),ui.dp(8));if(ui.modern){background=ui.modernBox(DesktopUi.MODERN_SURFACE,14);setPadding(ui.dp(14),ui.dp(14),ui.dp(14),ui.dp(14))}}
      welcome.addView(ImageView(requireContext()).apply{setImageResource(R.drawable.dc_prism_accounts);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(ui.dp(40),ui.dp(40)))
      welcome.addView(ui.text(tr("No accounts yet","Нет аккаунтов"),17,TEXT,true).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(-1,ui.dp(34)))
      welcome.addView(ui.emptyState(tr("Sign in with Microsoft to play Minecraft Java Edition. Local profiles are managed separately.","Войдите через Microsoft для игры в Minecraft Java Edition. Локальные профили управляются отдельно.")),LinearLayout.LayoutParams(-1,-2))
      welcome.addView(ui.button(tr("Add Microsoft","Добавить Microsoft"),true){ZHTools.swapFragmentWithAnim(this,MicrosoftLoginFragment::class.java,MicrosoftLoginFragment.TAG,null)},LinearLayout.LayoutParams(-1,ui.dp(if(ui.modern)48 else 42)))
      if(ui.modern)welcome.addView(ui.button(tr("Add Offline","Добавить локальный")){addLocal()},LinearLayout.LayoutParams(-1,ui.dp(48)).apply{topMargin=ui.dp(6)})
      area.addView(welcome,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER).apply{leftMargin=ui.dp(8);rightMargin=ui.dp(8)})
  };root.useView(area)
  val account=accounts.getOrNull(checked);root.actions.removeAllViews()
  root.action(tr("Add Microsoft","Добавить Microsoft")){ZHTools.swapFragmentWithAnim(this,MicrosoftLoginFragment::class.java,MicrosoftLoginFragment.TAG,null)}
  root.action(tr("Add Offline","Добавить локальный")){addLocal()}
  root.action(tr("Skin Studio","Студия скинов")){ZHTools.swapFragmentWithAnim(this,SkinStudioFragment::class.java,SkinStudioFragment.TAG,Bundle().apply{putString(SkinStudioFragment.ARG_ACCOUNT,account?.uniqueUUID)})}
  root.action(tr("Refresh","Обновить"),account!=null){account?.let{AccountsManager.performLogin(requireContext(),it)}}
  root.action(tr("Remove","Удалить"),account!=null){account?.let{a->if(!isTaskRunning())com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(requireContext()).setTitle(tr("Remove account?","Удалить аккаунт?")).setMessage(a.username).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->File(PathManager.DIR_ACCOUNT_NEW,a.uniqueUUID).delete();File(PathManager.DIR_USER_SKIN,a.uniqueUUID+".png").delete();AccountsManager.reload();selected=null;render()}.show()}}
  root.action(tr("Set Default","Выбрать основным"),account!=null){account?.let{if(!isTaskRunning())AccountsManager.currentAccount=it}}
 }
 override fun onStart(){super.onStart();EventBus.getDefault().register(this);AccountsManager.reload();render()};override fun onStop(){EventBus.getDefault().unregister(this);super.onStop()};@Subscribe(threadMode=ThreadMode.MAIN)fun event(e:AccountUpdateEvent){render()};override fun onDestroyView(){window=null;super.onDestroyView()};override fun slideIn(animPlayer:AnimPlayer){};override fun slideOut(animPlayer:AnimPlayer){}
}
