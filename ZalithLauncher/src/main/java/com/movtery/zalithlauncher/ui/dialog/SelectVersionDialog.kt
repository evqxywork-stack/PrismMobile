package com.movtery.zalithlauncher.ui.dialog

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.subassembly.versionlist.VersionListView
import com.movtery.zalithlauncher.ui.subassembly.versionlist.VersionSelectedListener
import com.movtery.zalithlauncher.ui.subassembly.versionlist.VersionType

/** Resource search's real Minecraft manifest filter in the same Prism window style. */
class SelectVersionDialog(context:Context):FullScreenDialog(context){
    private var selectedListener:VersionSelectedListener?=null
    private var selected=VersionType.RELEASE
    private val ui=DesktopUi(context)
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        compactModal(560,440)
        val window=PrismWindow(context,ui.tr("Minecraft version — Prism Mobile","Версия Minecraft — Prism Mobile"),false,false){dismiss()}
        window.heading(ui.tr("Choose Minecraft version","Выберите версию Minecraft"),R.drawable.dc_prism_minecraft)
        val body=ui.col()
        val tabs=ui.row()
        val scroll=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;addView(tabs)}
        val list=VersionListView(context).apply{
            setBackgroundColor(DesktopUi.TABLE)
            setVersionSelectedListener(object:VersionSelectedListener(){
                override fun onVersionSelected(version:String?){selectedListener?.onVersionSelected(version)}
            })
        }
        val choices=listOf(VersionType.RELEASE to R.string.generic_release,VersionType.SNAPSHOT to R.string.version_snapshot,VersionType.BETA to R.string.version_beta,VersionType.ALPHA to R.string.version_alpha)
        fun redraw(){
            tabs.removeAllViews()
            choices.forEach{(kind,res)->
                tabs.addView(ui.tab(context.getString(res),kind==selected){selected=kind;list.setVersionType(kind);redraw()},LinearLayout.LayoutParams(-2,ui.dp(36)))
            }
        }
        redraw()
        body.addView(scroll,LinearLayout.LayoutParams(-1,ui.dp(38)))
        val search=ui.edit(ui.tr("Find a version…","Найти версию…"))
        search.doAfterTextChanged{list.setFilterString(it?.toString().orEmpty())}
        body.addView(search,LinearLayout.LayoutParams(-1,ui.dp(38)).apply{topMargin=ui.dp(5);bottomMargin=ui.dp(5)})
        body.addView(list,LinearLayout.LayoutParams(-1,0,1f))
        window.useView(body)
        window.footer.gravity=Gravity.END or Gravity.CENTER_VERTICAL
        window.footer.addView(ui.button(ui.tr("Cancel","Отмена")){dismiss()},LinearLayout.LayoutParams(-2,ui.dp(38)))
        setContentView(window)
    }
    fun setOnVersionSelectedListener(versionSelectedListener:VersionSelectedListener?){selectedListener=versionSelectedListener}
}
