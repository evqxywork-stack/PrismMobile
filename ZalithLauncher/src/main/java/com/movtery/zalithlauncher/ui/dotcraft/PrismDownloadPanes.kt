package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.Button
import android.widget.TextView
import android.widget.ImageButton
import android.content.res.ColorStateList
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R

/** Reflow the version table and project details before measuring, not after layout.
 * This avoids a clipped side panel on narrow screens or when orientation/scale changes. */
class PrismDownloadPanes @JvmOverloads constructor(context:Context,attrs:AttributeSet?=null,defStyle:Int=0):
    LinearLayout(context,attrs,defStyle){
    private val ui by lazy{DesktopUi(context)}
    override fun onFinishInflate(){
        super.onFinishInflate()
        applyModern()
    }
    fun applyModern(){
        if(!ui.modern)return
        setBackgroundColor(DesktopUi.MODERN_BG)
        setPadding(ui.dp(7),ui.dp(4),ui.dp(7),ui.dp(4))
        val table=findViewById<LinearLayout>(R.id.mods_layout)
        val details=findViewById<LinearLayout>(R.id.operate_layout)
        table?.getChildAt(0)?.let{header->
            header.setBackgroundColor(DesktopUi.MODERN_BG)
            if(header is TextView){header.textSize=15f;header.setTextColor(DesktopUi.TEXT)}
        }
        table?.getChildAt(1)?.setBackgroundColor(DesktopUi.MODERN_BG)
        details?.background=ui.modernBox(DesktopUi.MODERN_SURFACE,10,DesktopUi.MODERN_ELEVATED)
        details?.setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10))
        findViewById<RecyclerView>(R.id.recyclerView)?.setPadding(ui.dp(3),ui.dp(3),ui.dp(3),ui.dp(3))
        findViewById<TextView>(R.id.title)?.setTextColor(DesktopUi.TEXT)
        findViewById<TextView>(R.id.description)?.setTextColor(DesktopUi.MUTED)
        findViewById<TextView>(R.id.select_title)?.setTextColor(DesktopUi.BLUE)
        listOf(R.id.refresh_button,R.id.return_button,R.id.launch_link).forEach{id->
            findViewById<Button>(id)?.apply{
                backgroundTintList=null;stateListAnimator=null;background=ui.commandBox(false)
                setTextColor(DesktopUi.TEXT);isAllCaps=false;minHeight=ui.dp(40)
            }
        }
        findViewById<ImageButton>(R.id.back_to_top)?.apply{background=ui.commandBox(false);backgroundTintList=null}
        findViewById<TextView>(R.id.failed_to_load)?.background=ui.modernBox(DesktopUi.MODERN_ELEVATED,8)
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        val narrow=MeasureSpec.getSize(widthMeasureSpec)/resources.displayMetrics.density<560
        val desired=if(narrow)VERTICAL else HORIZONTAL
        val table=findViewById<LinearLayout>(R.id.mods_layout)
        val details=findViewById<LinearLayout>(R.id.operate_layout)
        if((orientation!=desired || ui.modern&&!narrow&&(details?.layoutParams as? LayoutParams)?.weight!=1.3f) && table!=null && details!=null){
            orientation=desired
            table.layoutParams=LayoutParams(if(narrow)-1 else 0,if(narrow)0 else -1,if(narrow)2.2f else 2f)
            details.layoutParams=LayoutParams(if(narrow)-1 else 0,if(narrow)0 else -1,if(ui.modern&&!narrow)1.3f else 1f).apply{if(ui.modern){if(narrow)topMargin=ui.dp(6)else marginStart=ui.dp(6)}}
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}
