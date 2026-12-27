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
                    setHorizontalWeight(R.id.download_layout,5.8f)
                    setHorizontalWeight(R.id.operate_layout,3.8f)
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
            if(ui.modern)wide!!.applyTo(this)
        }
        val density=resources.displayMetrics.density
        val width=MeasureSpec.getSize(widthMeasureSpec)/density
        val height=MeasureSpec.getSize(heightMeasureSpec)/density
        val narrow=width<560 && (height>=352 || width<420)
        if(narrow!=narrowApplied && wide!=null){
            narrowApplied=narrow
            (if(narrow)stacked else wide)!!.applyTo(this)
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}

/** Style only the real, bound browser widgets in Modern mode, never replacing listeners. */
object PrismResourceBrowserAppearance {
    fun apply(binding:com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding){
        val ui=DesktopUi(binding.root.context)
        if(!ui.modern)return
        val b=binding
        fun button(view:android.widget.Button,accent:Boolean=false){
            view.backgroundTintList=null;view.background=ui.commandBox(accent);view.stateListAnimator=null
            view.isAllCaps=false;view.minHeight=ui.dp(40);view.minimumHeight=ui.dp(40)
            view.setTextColor(if(accent)DesktopUi.MODERN_INK else DesktopUi.TEXT)
        }
        b.root.setBackgroundColor(DesktopUi.MODERN_BG)
        b.filterToggle.text=ui.tr("Filters","Фильтры")
        button(b.filterToggle)
        b.nameEdit.background=ui.fieldBox();b.nameEdit.setTextColor(DesktopUi.TEXT);b.nameEdit.setHintTextColor(DesktopUi.MUTED)
        b.searchView.background=ui.commandBox(true);b.searchView.backgroundTintList=null
        b.searchView.imageTintList=android.content.res.ColorStateList.valueOf(DesktopUi.MODERN_INK)
        b.searchView.stateListAnimator=null
        b.recyclerView.setBackgroundColor(DesktopUi.MODERN_BG)
        b.recyclerView.setPadding(ui.dp(5),ui.dp(3),ui.dp(5),ui.dp(3))
        b.sortLayout.background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_SURFACE,8)
        b.sortTextview.setTextColor(DesktopUi.MUTED)
        b.operateMainLayout.background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED,10)
        listOf(b.platformSpinner,b.categorySpinner,b.modloaderSpinner,b.sortSpinner).forEach{
            it.background=ui.fieldBox();it.setTextColor(DesktopUi.TEXT)
        }
        b.selectedMcVersionView.background=ui.fieldBox();b.selectedMcVersionView.setTextColor(DesktopUi.TEXT)
        b.selectedMcVersionView.setHintTextColor(DesktopUi.MUTED)
        button(b.installButton);button(b.reset);button(b.returnButton);button(b.applyBrowserFilters,true)
        b.applyBrowserFilters.layoutParams=b.applyBrowserFilters.layoutParams.apply{height=ui.dp(44)}
        b.loadingLayout.background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED,10)
        b.statusText.background=ui.clickBox(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED)
    }
}
