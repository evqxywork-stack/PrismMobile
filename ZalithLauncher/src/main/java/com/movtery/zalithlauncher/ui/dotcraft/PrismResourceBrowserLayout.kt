package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.util.AttributeSet
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import com.movtery.zalithlauncher.R

/** Measure against the real content width (including Prism's navigation rail and UI scale).
 * On portrait and narrow devices the details/filters panel lives below the result list. */
class PrismResourceBrowserLayout @JvmOverloads constructor(
    context:Context,attrs:AttributeSet?=null,defStyle:Int=0
):ConstraintLayout(context,attrs,defStyle){
    private val ui by lazy{DesktopUi(context)}
    private var wide:ConstraintSet?=null
    private var stacked:ConstraintSet?=null
    private var narrowApplied=false
    private var listOnly:ConstraintSet?=null
    private var lastListOnly=false
    /** Nova displays the catalog at full width until a user asks for an inspector. */
    fun setInspectorVisible(show:Boolean){
        findViewById<android.view.View>(R.id.operate_layout).visibility=if(show)android.view.View.VISIBLE else android.view.View.GONE
        requestLayout()
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        if(wide==null && childCount>0){
            wide=ConstraintSet().apply{
                clone(this@PrismResourceBrowserLayout)
                if(ui.modern){
                    // Two compact toolbar rows above the results; the right hand detail
                    // surface remains full-height. Search and all existing controls retain IDs.
                    clear(R.id.sort_layout,ConstraintSet.BOTTOM)
                    clear(R.id.sort_layout,ConstraintSet.TOP)
                    connect(R.id.sort_layout,ConstraintSet.TOP,R.id.name_edit,ConstraintSet.BOTTOM,ui.dp(4))
                    constrainHeight(R.id.sort_layout,ui.dp(40))
                    clear(R.id.download_layout,ConstraintSet.TOP)
                    clear(R.id.download_layout,ConstraintSet.BOTTOM)
                    connect(R.id.download_layout,ConstraintSet.TOP,R.id.sort_layout,ConstraintSet.BOTTOM,ui.dp(4))
                    connect(R.id.download_layout,ConstraintSet.BOTTOM,ConstraintSet.PARENT_ID,ConstraintSet.BOTTOM,0)
                    setHorizontalWeight(R.id.download_layout,if(ui.nova)7.0f else 5.8f)
                    setHorizontalWeight(R.id.operate_layout,if(ui.nova)3.5f else 3.8f)
                }
            }
            stacked=ConstraintSet().apply{
                clone(wide!!)
                val ids=intArrayOf(R.id.download_layout,R.id.sort_layout,R.id.operate_layout)
                for(id in ids){
                    clear(id,ConstraintSet.START);clear(id,ConstraintSet.END)
                    clear(id,ConstraintSet.TOP);clear(id,ConstraintSet.BOTTOM)
                    connect(id,ConstraintSet.START,ConstraintSet.PARENT_ID,ConstraintSet.START,0)
                    connect(id,ConstraintSet.END,ConstraintSet.PARENT_ID,ConstraintSet.END,0)
                    constrainWidth(id,0)
                }
                constrainHeight(R.id.download_layout,0);constrainHeight(R.id.operate_layout,0)
                // Explicit split avoids mixing a fixed-height sort row with MATCH_CONSTRAINT
                // weighted chain children (which ConstraintLayout may resolve ambiguously).
                if(ui.modern){
                    connect(R.id.sort_layout,ConstraintSet.TOP,R.id.name_edit,ConstraintSet.BOTTOM,ui.dp(4))
                    connect(R.id.download_layout,ConstraintSet.TOP,R.id.sort_layout,ConstraintSet.BOTTOM,ui.dp(4))
                    connect(R.id.download_layout,ConstraintSet.BOTTOM,R.id.prism_browser_split,ConstraintSet.TOP,0)
                }else{
                    connect(R.id.download_layout,ConstraintSet.TOP,R.id.name_edit,ConstraintSet.BOTTOM,0)
                    connect(R.id.download_layout,ConstraintSet.BOTTOM,R.id.sort_layout,ConstraintSet.TOP,0)
                    connect(R.id.sort_layout,ConstraintSet.BOTTOM,R.id.prism_browser_split,ConstraintSet.TOP,0)
                }
                connect(R.id.operate_layout,ConstraintSet.TOP,R.id.prism_browser_split,ConstraintSet.BOTTOM,0)
                connect(R.id.operate_layout,ConstraintSet.BOTTOM,ConstraintSet.PARENT_ID,ConstraintSet.BOTTOM,0)
                setMargin(R.id.download_layout,ConstraintSet.TOP,(5*resources.displayMetrics.density).toInt())
                setMargin(R.id.operate_layout,ConstraintSet.TOP,(2*resources.displayMetrics.density).toInt())
            }
            for(i in 0 until childCount){
                val id=getChildAt(i).id
                if(id!=android.view.View.NO_ID){
                    wide!!.setVisibilityMode(id,ConstraintSet.VISIBILITY_MODE_IGNORE)
                    stacked!!.setVisibilityMode(id,ConstraintSet.VISIBILITY_MODE_IGNORE)
                }
            }
            if(ui.nova)listOnly=ConstraintSet().apply{
                clone(wide!!)
                clear(R.id.download_layout,ConstraintSet.END)
                connect(R.id.download_layout,ConstraintSet.END,ConstraintSet.PARENT_ID,ConstraintSet.END,0)
                constrainWidth(R.id.download_layout,0)
            }
            if(ui.modern)wide!!.applyTo(this)
        }
        val density=resources.displayMetrics.density
        val width=MeasureSpec.getSize(widthMeasureSpec)/density
        val height=MeasureSpec.getSize(heightMeasureSpec)/density
        val narrow=width<560 && (height>=352 || width<420)
        val only=ui.nova&&findViewById<android.view.View>(R.id.operate_layout).visibility==android.view.View.GONE
        if((narrow!=narrowApplied||only!=lastListOnly)&&wide!=null){
            narrowApplied=narrow;lastListOnly=only
            (if(only)listOnly else if(narrow)stacked else wide)!!.applyTo(this)
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}

/** Style only the real, bound browser widgets in Modern mode, never replacing listeners. */
object PrismResourceBrowserAppearance {
    fun providers(binding:com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding,
                  selected:()->com.movtery.zalithlauncher.feature.download.enums.Platform,
                  select:(com.movtery.zalithlauncher.feature.download.enums.Platform)->Unit):()->Unit {
        val ui=DesktopUi(binding.root.context)
        if(!ui.nova)return {}
        val quick=binding.sortLayout.findViewById<android.view.View>(R.id.nova_quick_import)?:return {}
        val strip=ui.row().apply{id=R.id.nova_provider_strip;gravity=android.view.Gravity.CENTER_VERTICAL;background=ui.modernBox(DesktopUi.NOVA_BG,10,DesktopUi.NOVA_EDGE);setPadding(ui.dp(2),0,ui.dp(2),0)}
        val buttons=com.movtery.zalithlauncher.feature.download.enums.Platform.entries.associateWith{provider->
            ui.button(provider.pName){select(provider)}.apply{
                contentDescription=provider.pName;setPadding(ui.dp(7),0,ui.dp(7),0)
                val logo=ui.context.getDrawable(if(provider.pName=="Modrinth")R.drawable.ic_modrinth else R.drawable.ic_curseforge)?.mutate()?.apply{setBounds(0,0,ui.dp(14),ui.dp(14))}
                setCompoundDrawablesRelative(logo,null,null,null);compoundDrawablePadding=ui.dp(4);textSize=12f
                strip.addView(this,android.widget.LinearLayout.LayoutParams(ui.dp(if(provider.pName=="Modrinth")101 else 109),ui.dp(36)).apply{marginEnd=ui.dp(2)})
            }
        }
        binding.sortLayout.addView(strip,androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(-2,ui.dp(40)).apply{endToStart=quick.id;topToTop=0;bottomToBottom=0;leftMargin=ui.dp(4)})
        (binding.sortSpinner.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams).let{it.endToStart=strip.id;binding.sortSpinner.layoutParams=it}
        fun reflow(){val show=binding.sortLayout.width>=ui.dp(615);strip.visibility=if(show)android.view.View.VISIBLE else android.view.View.GONE}
        binding.sortLayout.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->reflow()}
        strip.visibility=android.view.View.GONE
        val refresh:()->Unit={buttons.forEach{(provider,button)->button.isSelected=provider==selected();button.background=ui.flatRow(provider==selected(),android.graphics.Color.TRANSPARENT);button.setTextColor(if(provider==selected())ui.accent else DesktopUi.NOVA_MUTED)}}
        refresh();return refresh
    }
    fun apply(binding:com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding){
        val ui=DesktopUi(binding.root.context)
        if(!ui.modern)return
        val b=binding
        fun button(view:android.widget.Button,accent:Boolean=false){
            view.backgroundTintList=null;view.background=ui.commandBox(accent);view.stateListAnimator=null
            view.isAllCaps=false;view.minHeight=ui.dp(40);view.minimumHeight=ui.dp(40)
            view.setTextColor(if(accent)DesktopUi.MODERN_INK else DesktopUi.TEXT);if(ui.nova)ui.animatePress(view)
        }
        b.root.setBackgroundColor(ui.canvas)
        b.filterToggle.text=ui.tr("Filters","Фильтры")
        button(b.filterToggle)
        b.nameEdit.background=ui.fieldBox();b.nameEdit.setTextColor(DesktopUi.TEXT);b.nameEdit.setHintTextColor(DesktopUi.MUTED)
        if(ui.nova){
            b.nameEdit.typeface=android.graphics.Typeface.DEFAULT
            val icon=ui.context.getDrawable(R.drawable.ic_search)?.mutate()?.apply{setTint(DesktopUi.NOVA_MUTED);setBounds(0,0,ui.dp(17),ui.dp(17))}
            b.nameEdit.setCompoundDrawablesRelative(icon,null,null,null);b.nameEdit.compoundDrawablePadding=ui.dp(8)
            ui.buttonIcon(b.filterToggle,R.drawable.nova_gear);b.filterToggle.setPadding(ui.dp(7),0,ui.dp(7),0);b.filterToggle.layoutParams=b.filterToggle.layoutParams.apply{width=ui.dp(108)}
            if(android.os.Build.VERSION.SDK_INT>=29)b.recyclerView.verticalScrollbarThumbDrawable=ui.modernBox(DesktopUi.NOVA_EDGE,3)
        }
        b.searchView.background=ui.commandBox(true);b.searchView.backgroundTintList=null
        b.searchView.imageTintList=android.content.res.ColorStateList.valueOf(DesktopUi.MODERN_INK)
        b.searchView.stateListAnimator=null;if(ui.nova)ui.animatePress(b.searchView)
        b.recyclerView.setBackgroundColor(ui.canvas)
        b.recyclerView.setPadding(ui.dp(5),ui.dp(3),ui.dp(5),ui.dp(3))
        b.sortLayout.background=if(ui.nova)null else ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_SURFACE,8)
        b.sortTextview.setTextColor(DesktopUi.MUTED)
        b.operateMainLayout.background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_SURFACE,if(ui.nova)18 else 10)
        listOf(b.platformSpinner,b.categorySpinner,b.modloaderSpinner,b.sortSpinner).forEach{
            it.background=ui.fieldBox();it.setTextColor(DesktopUi.TEXT)
        }
        b.selectedMcVersionView.background=ui.fieldBox();b.selectedMcVersionView.setTextColor(DesktopUi.TEXT)
        b.selectedMcVersionView.setHintTextColor(DesktopUi.MUTED)
        button(b.installButton);button(b.reset);button(b.returnButton);button(b.applyBrowserFilters,true)
        b.applyBrowserFilters.layoutParams=b.applyBrowserFilters.layoutParams.apply{height=ui.dp(44)}
        if(ui.nova&&b.sortLayout.findViewById<android.view.View>(R.id.nova_quick_import)==null){
            val quick=ui.button(ui.tr("Import","Импорт")){if(b.installButton.isEnabled)b.installButton.performClick()}.apply{
                id=R.id.nova_quick_import;contentDescription=ui.tr("Import local file","Импорт файла");ui.buttonIcon(this,R.drawable.nova_folder)
            }
            b.sortLayout.addView(quick,androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(ui.dp(105),ui.dp(40)).apply{
                endToEnd=0;topToTop=0;bottomToBottom=0;marginStart=ui.dp(5)
            })
            val lp=b.sortSpinner.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            lp.endToEnd=-1;lp.endToStart=quick.id;lp.marginEnd=ui.dp(6);b.sortSpinner.layoutParams=lp
        }
        b.loadingLayout.background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED,10)
        b.statusText.background=ui.clickBox(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED)
    }
}
