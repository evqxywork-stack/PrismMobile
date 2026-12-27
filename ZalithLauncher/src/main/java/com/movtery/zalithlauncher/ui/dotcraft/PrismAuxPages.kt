package com.movtery.zalithlauncher.ui.dotcraft

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat

/** Modern-only navigation for auxiliary modal tools. Classic retains its original
 * consecutive groups. Switching pages only changes visibility, never discards
 * editable views or invokes a tool action. Each page keeps its own scroll position. */
internal class PrismAuxPages(
    private val ui:DesktopUi,
    private val body:LinearLayout,
    private val scroll:ScrollView,
    host:LinearLayout,
    private val labels:List<String>
){
    private val pageScroll=IntArray(labels.size)
    private var pages=emptyList<LinearLayout>()
    private val buttons=ArrayList<TextView>()
    private var active=0
    private var strip:HorizontalScrollView?=null
    private var enabled=true
    init{
        require(labels.isNotEmpty())
        if(ui.modern){
            val rail=ui.row().apply{
                gravity=Gravity.CENTER_VERTICAL
                setPadding(ui.dp(7),ui.dp(2),ui.dp(7),ui.dp(3))
                setBackgroundColor(DesktopUi.MODERN_SURFACE)
            }
            val tabScroll=HorizontalScrollView(ui.context).apply{
                isFillViewport=true;isHorizontalScrollBarEnabled=false
                addView(rail,FrameLayout.LayoutParams(-2,-2))
            }
            strip=tabScroll
            labels.forEachIndexed{i,label->
                // A plain clickable text view retains its navigation style in the
                // native widget skin pass; accessibility exposes it as a button.
                val tab=ui.text(label,13,DesktopUi.TEXT,i==active).apply{
                    gravity=Gravity.CENTER
                    minimumHeight=ui.dp(48);minimumWidth=ui.dp(72)
                    maxLines=2
                    setPadding(ui.dp(13),ui.dp(5),ui.dp(13),ui.dp(5))
                    contentDescription=label
                    isFocusable=true
                    setOnClickListener{select(i)}
                }
                ViewCompat.setAccessibilityDelegate(tab,object:AccessibilityDelegateCompat(){
                    override fun onInitializeAccessibilityNodeInfo(host:View,info:AccessibilityNodeInfoCompat){
                        super.onInitializeAccessibilityNodeInfo(host,info)
                        info.className="android.widget.Button"
                        info.isSelected=tab.isSelected
                    }
                })
                rail.addView(tab,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=ui.dp(3)})
                buttons.add(tab)
            }
            val index=host.indexOfChild(scroll)
            check(index>=0)
            val h=ui.dp(54)
            host.addView(tabScroll,index,LinearLayout.LayoutParams(-1,h))
            (scroll.layoutParams as LinearLayout.LayoutParams).let{lp->
                if(lp.height>0){lp.height=(lp.height-h).coerceAtLeast(ui.dp(80));scroll.layoutParams=lp}
            }
            paintTabs()
        }
    }
    /** Call after the container is rebuilt. Shared status elements may be added before/after pages. */
    fun reset(){
        if(!ui.modern)return
        pages=labels.mapIndexed{i,_->
            ui.col().apply{
                setPadding(ui.dp(2),ui.dp(1),ui.dp(2),ui.dp(4))
                visibility=if(i==active)View.VISIBLE else View.GONE
                body.addView(this,LinearLayout.LayoutParams(-1,-2))
            }
        }
        paintTabs()
        scroll.post{scroll.scrollTo(0,pageScroll[active])}
    }
    fun page(i:Int):LinearLayout=if(ui.modern)pages[i] else body
    fun remember(){if(ui.modern)pageScroll[active]=scroll.scrollY}
    fun setNavigationEnabled(value:Boolean){
        enabled=value
        if(ui.modern)paintTabs()
    }
    fun select(i:Int){
        if(!ui.modern||!enabled||i !in labels.indices||i==active)return
        remember()
        active=i
        pages.forEachIndexed{j,view->view.visibility=if(j==active)View.VISIBLE else View.GONE}
        paintTabs()
        scroll.post{scroll.scrollTo(0,pageScroll[active])}
        strip?.post{
            val row=buttons[active]
            val target=(row.left-(strip?.width?:0)/3).coerceAtLeast(0)
            strip?.smoothScrollTo(target,0)
        }
    }
    private fun paintTabs(){
        buttons.forEachIndexed{i,tab->
            val selected=i==active
            tab.isSelected=selected;tab.isEnabled=enabled;tab.isFocusable=enabled
            tab.alpha=if(enabled)1f else .65f
            tab.setTextColor(if(selected)DesktopUi.BLUE else DesktopUi.MUTED)
            tab.typeface=Typeface.create(tab.typeface,if(selected)Typeface.BOLD else Typeface.NORMAL)
            val shape=GradientDrawable().apply{
                setColor(if(selected)DesktopUi.MODERN_SELECTED else Color.TRANSPARENT)
                cornerRadius=ui.dp(8).toFloat()
            }
            tab.background=RippleDrawable(ColorStateList.valueOf(0x24FFFFFF),shape,null)
        }
    }
}
