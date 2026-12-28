package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.accounts.AccountsManager
import com.movtery.zalithlauncher.ui.fragment.BaseFragment
import net.kdt.pojavlaunch.fragments.MainMenuFragment

/** One stable navigation vocabulary for Nova's top-level destinations. */
object NovaWorkspaceNav {
    data class Route(val id:String,val label:String,val icon:Int)
    fun routes(ui:DesktopUi)=listOf(
        Route("library",ui.tr("Play","Играть"),R.drawable.nova_play),
        Route("catalog",ui.tr("Mods","Моды"),R.drawable.nova_mods),
        Route("resourcepacks",ui.tr("Resource packs","Ресурспаки"),R.drawable.nova_layers),
        Route("shaders",ui.tr("Shaders","Шейдеры"),R.drawable.nova_sun),
        Route("next_skin",ui.tr("Skins","Скины"),R.drawable.nova_person),
        Route("folders",ui.tr("Files","Файлы"),R.drawable.nova_folder),
        Route("diagnostics",ui.tr("Tools","Инструменты"),R.drawable.nova_tools),
        Route("settings",ui.tr("Settings","Настройки"),R.drawable.nova_gear)
    )
    fun section(ui:DesktopUi,id:String):String?=when(id){
        "library"->ui.tr("PLAY","ИГРА")
        "catalog"->ui.tr("DISCOVER","КАТАЛОГ")
        "next_skin"->ui.tr("WORKSPACE","ИНСТРУМЕНТЫ")
        else->null
    }
    fun accountLabel(ui:DesktopUi)=runCatching{AccountsManager.currentAccount?.username}.getOrNull()?.takeIf{it.isNotBlank()}?:ui.tr("Accounts","Аккаунты")
    /** Use the real root controller. Switching a top-level page does not accumulate a
     * stack of sibling fragments. Editors get their own save/busy guard before leaving. */
    fun navigate(owner:BaseFragment,id:String) {
        if(!owner.isAdded||owner.isTaskRunning()||!owner.onBackPressed())return
        val fm=owner.requireActivity().supportFragmentManager
        if(fm.isStateSaved)return
        val root=fm.findFragmentByTag(MainMenuFragment.TAG) as? MainMenuFragment ?:return
        fm.popBackStackImmediate(MainMenuFragment.TAG,0)
        if(root.isAdded&&id!="library")root.view?.post{if(root.isAdded)root.action(id)}
    }
    fun menu(anchor:View,selected:String,action:(String)->Unit) {
        val ui=DesktopUi(anchor.context)
        PrismMenu.show(anchor,ui.tr("Navigation","Навигация"),routes(ui).map{r->
            PrismMenu.Item(r.label,r.icon,selected=r.id==selected){action(r.id)}
        })
    }
    class Rail(context:Context,private var selected:String,private val action:(String)->Unit):LinearLayout(context){
        private val ui=DesktopUi(context)
        private val labels=linkedMapOf<String,TextView>()
        private val rows=linkedMapOf<String,LinearLayout>()
        private val sectionLabels=mutableListOf<View>()
        private var compactMode:Boolean?=null
        private val brandText=ui.col()
        init{
            orientation=VERTICAL;background=ui.modernBox(DesktopUi.NOVA_SURFACE,0,DesktopUi.NOVA_EDGE);setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))
            val brand=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(4),0,0,0)}
            brand.addView(ImageView(context).apply{setImageResource(R.drawable.prism_mobile_mark)},LayoutParams(ui.dp(29),ui.dp(29)))
            brandText.addView(ui.text("Prism Mobile",14,DesktopUi.TEXT,true))
            brandText.addView(ui.text("Java Edition",10,DesktopUi.MUTED))
            brand.addView(brandText,LayoutParams(0,-2,1f).apply{marginStart=ui.dp(6)})
            addView(brand,LayoutParams(-1,ui.dp(47)))
            val container=ui.col()
            val scroll=ScrollView(context).apply{isVerticalScrollBarEnabled=false;addView(container,FrameLayout.LayoutParams(-1,-2))}
            addView(scroll,LayoutParams(-1,0,1f))
            routes(ui).forEach{r->
                section(ui,r.id)?.let{section->
                    val label=ui.text(section,10,DesktopUi.MUTED,true).apply{letterSpacing=.07f;setPadding(ui.dp(8),0,0,0)}
                    sectionLabels.add(label);container.addView(label,LayoutParams(-1,ui.dp(21)))
                }
                val row=ui.row().apply{
                    gravity=Gravity.CENTER_VERTICAL;isFocusable=true;contentDescription=r.label;tooltipText=r.label
                    setPadding(ui.dp(8),0,ui.dp(5),0)
                    addView(ImageView(context).apply{setImageResource(ui.iconRes(r.icon));importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO},LayoutParams(ui.dp(20),ui.dp(20)))
                    val label=ui.text(r.label,13,DesktopUi.TEXT).apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
                    addView(label,LayoutParams(0,-2,1f).apply{marginStart=ui.dp(9)})
                    labels[r.id]=label
                    setOnClickListener{action(r.id)}
                }
                rows[r.id]=row;container.addView(row,LayoutParams(-1,ui.dp(44)).apply{bottomMargin=ui.dp(2)})
            }
            val footer=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(5),0,0,0)}
            footer.addView(ui.text(com.movtery.zalithlauncher.BuildConfig.VERSION_NAME,10,DesktopUi.MUTED),LayoutParams(0,-2,1f))
            footer.addView(ui.button("⋯"){action("more_tools")}.apply{contentDescription=ui.tr("More","Ещё");setPadding(0,0,0,0)},LayoutParams(ui.dp(38),ui.dp(38)))
            addView(footer,LayoutParams(-1,ui.dp(40)));select(selected)
        }
        fun select(id:String){
            selected=id
            rows.forEach{(key,row)->row.isSelected=key==id;row.background=ui.novaSelection(key==id)
                labels[key]?.setTextColor(if(key==id)DesktopUi.NOVA_TEXT else DesktopUi.NOVA_MUTED)
                (row.getChildAt(0) as ImageView).imageTintList=android.content.res.ColorStateList.valueOf(if(key==id)ui.accent else DesktopUi.NOVA_MUTED)
            }
        }
        fun compact(value:Boolean){
            if(compactMode==value)return;compactMode=value
            brandText.visibility=if(value)GONE else VISIBLE
            sectionLabels.forEach{it.visibility=if(value)GONE else VISIBLE}
            rows.forEach{(id,row)->labels[id]?.visibility=if(value)GONE else VISIBLE
                row.gravity=if(value)Gravity.CENTER else Gravity.CENTER_VERTICAL
                row.setPadding(if(value)0 else ui.dp(8),0,if(value)0 else ui.dp(5),0)
            }
        }
    }
}

/** Responsive split of real setting groups, not a second representation of their values. */
class NovaColumns(context:Context):LinearLayout(context) {
    private val ui=DesktopUi(context)
    val left=ui.col()
    val right=ui.col()
    private var wide:Boolean?=null
    init{addView(left);addView(right)}
    override fun onMeasure(wSpec:Int,hSpec:Int){
        val both=MeasureSpec.getSize(wSpec)>=ui.dp(650)
        if(wide!=both){
            wide=both;orientation=if(both)HORIZONTAL else VERTICAL
            left.layoutParams=if(both)LayoutParams(0,-2,1f).apply{marginEnd=ui.dp(14)}else LayoutParams(-1,-2)
            right.layoutParams=if(both)LayoutParams(0,-2,1f).apply{marginStart=ui.dp(14)}else LayoutParams(-1,-2)
        }
        super.onMeasure(wSpec,hSpec)
    }
}
