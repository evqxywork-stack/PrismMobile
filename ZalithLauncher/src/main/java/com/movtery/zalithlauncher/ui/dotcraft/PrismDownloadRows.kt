package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView

/** One compact selectable table entry for Minecraft versions and downloadable files. */
class PrismDownloadRow(context: Context): LinearLayout(context) {
    private val ui=DesktopUi(context)
    private val icon=ImageView(context)
    private val labels=ui.col()
    private val name=ui.text("",14,DesktopUi.TEXT,true)
    private val info=ui.text("",12,DesktopUi.MUTED)
    private val detail=ui.text("",12,DesktopUi.MUTED)
    private val marker=ui.text("",13,DesktopUi.BLUE,true)
    init {
        orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL
        setPadding(ui.dp(if(ui.modern)12 else 9),ui.dp(5),ui.dp(9),ui.dp(5))
        layoutParams=RecyclerView.LayoutParams(-1,-2).apply{if(ui.modern)bottomMargin=ui.dp(5)}
        minimumHeight=ui.dp(if(ui.modern)56 else 50)
        icon.scaleType=ImageView.ScaleType.FIT_CENTER
        addView(icon,LayoutParams(ui.dp(30),ui.dp(30)).apply{marginEnd=ui.dp(10)})
        name.maxLines=2;name.ellipsize=TextUtils.TruncateAt.END
        info.maxLines=2;info.ellipsize=TextUtils.TruncateAt.END
        detail.maxLines=2;detail.ellipsize=TextUtils.TruncateAt.END
        labels.gravity=Gravity.CENTER_VERTICAL
        labels.addView(name,LayoutParams(-1,-2));labels.addView(info,LayoutParams(-1,-2).apply{topMargin=ui.dp(3)})
        labels.addView(detail,LayoutParams(-1,-2).apply{topMargin=ui.dp(2)})
        addView(labels,LayoutParams(0,-2,1f));marker.gravity=Gravity.CENTER
        addView(marker,LayoutParams(ui.dp(26),-1))
        isFocusable=true
    }
    fun bind(title:String,metadata:String,secondary:String,image:Int,chosen:Boolean,index:Int,action:()->Unit){
        icon.setImageResource(image)
        name.text=title;info.text=metadata;info.visibility=if(metadata.isBlank())GONE else VISIBLE
        detail.text=secondary;detail.visibility=if(secondary.isBlank())GONE else VISIBLE
        marker.text=if(chosen)"✓" else "›"
        marker.setTextColor(if(chosen)DesktopUi.BLUE else DesktopUi.MUTED)
        isSelected=chosen;background=if(ui.modern)ui.clickBox(
            if(chosen)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_SURFACE,
            if(chosen)DesktopUi.BLUE else DesktopUi.MODERN_SURFACE)
        else ui.clickBox(if(chosen)DesktopUi.SELECT else if(index%2==0)DesktopUi.TABLE else DesktopUi.ALT,
            if(chosen)DesktopUi.BLUE else if(index%2==0)DesktopUi.TABLE else DesktopUi.ALT)
        contentDescription=listOf(title,metadata,secondary).filter{it.isNotBlank()}.joinToString(", ")
        setOnClickListener{action()}
    }
}
