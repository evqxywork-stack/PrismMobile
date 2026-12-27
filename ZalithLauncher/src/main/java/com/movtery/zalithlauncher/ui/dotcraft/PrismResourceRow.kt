package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.download.enums.Classify
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ModInfoItem
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.utils.NumberWithUnits
import com.movtery.zalithlauncher.utils.ZHTools

/** Alternate modern result row; entire row is one accessible and non-overlapping touch target. */
class PrismResourceRow(context:Context):LinearLayout(context){
    private val ui=DesktopUi(context)
    private val icon=ImageView(context)
    private val title=ui.text("",14,DesktopUi.TEXT,true)
    private val summary=ui.text("",12,DesktopUi.MUTED)
    private val meta=ui.text("",11,if(ui.nova)ui.link else DesktopUi.MUTED)
    private val source=ImageView(context)
    private val marker=ui.text("›",16,DesktopUi.MUTED)
    private val openButton=ui.button(ui.tr("Open","Открыть"),true){}
    init{
        orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;isFocusable=true;isClickable=true
        minimumHeight=ui.dp(if(ui.nova)68 else 60)
        setPadding(ui.dp(10),ui.dp(7),ui.dp(9),ui.dp(7))
        layoutParams=RecyclerView.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(if(ui.nova)6 else 1)}
        icon.scaleType=ImageView.ScaleType.FIT_CENTER
        icon.background=null
        icon.clipToOutline=true;icon.setPadding(ui.dp(2),ui.dp(2),ui.dp(2),ui.dp(2))
        addView(icon,LayoutParams(ui.dp(40),ui.dp(40)).apply{marginEnd=ui.dp(10)})
        val labels=ui.col()
        listOf(title,summary,meta).forEach{
            it.maxLines=1;it.ellipsize=TextUtils.TruncateAt.END;it.isClickable=false;it.isFocusable=false
            labels.addView(it,LayoutParams(-1,-2).apply{bottomMargin=ui.dp(2)})
        }
        title.maxLines=2
        addView(labels,LayoutParams(0,-2,1f))
        source.scaleType=ImageView.ScaleType.FIT_CENTER
        addView(source,LayoutParams(ui.dp(18),ui.dp(18)).apply{marginStart=ui.dp(5)})
        marker.gravity=Gravity.CENTER
        if(ui.nova){
            openButton.textSize=12f;openButton.setPadding(ui.dp(9),0,ui.dp(9),0)
            addView(openButton,LayoutParams(-2,ui.dp(44)).apply{marginStart=ui.dp(7)})
        }else addView(marker,LayoutParams(ui.dp(22),-2).apply{marginStart=ui.dp(4)})
        listOf(icon,source,marker).forEach{it.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
        labels.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        choose(false)
    }
    fun choose(chosen:Boolean){
        isSelected=chosen
        background=ui.flatRow(chosen,if(ui.nova)DesktopUi.NOVA_SURFACE else DesktopUi.MODERN_SURFACE)
        marker.text=if(chosen)"✓" else "›";marker.setTextColor(if(chosen)ui.accent else DesktopUi.MUTED)
    }
    fun bind(item:InfoItem,shownTitle:String,chosen:Boolean,action:()->Unit){
        title.text=shownTitle;summary.text=item.description
        summary.visibility=if(item.description.isBlank())GONE else VISIBLE
        val count=NumberWithUnits.formatNumberWithUnit(item.downloadCount,ZHTools.isEnglish(context))
        val author=item.author?.joinToString(", ").orEmpty()
        val loaders=(item as? ModInfoItem)?.modloaders?.joinToString(", "){it.loaderName}.orEmpty()
        val details=listOf(author,ui.tr("Downloads: $count","Загрузок: $count"),loaders,item.platform.pName).filter{it.isNotBlank()}
        meta.text=details.joinToString("  ·  ")
        source.setImageResource(if(item.platform==Platform.MODRINTH)R.drawable.ic_modrinth else R.drawable.ic_curseforge)
        Glide.with(context).clear(icon)
        icon.setImageResource(when(item.classify){
            Classify.MOD->R.drawable.dc_prism_loadermods
            Classify.RESOURCE_PACK->R.drawable.dc_prism_resourcepacks
            Classify.SHADER_PACK->R.drawable.dc_prism_shaderpacks
            Classify.WORLD->R.drawable.dc_prism_worlds
            else->R.drawable.dc_prism_centralmods
        })
        item.iconUrl?.let{Glide.with(context).load(it).apply{
            if(!AllSettings.resourceImageCache.getValue())diskCacheStrategy(DiskCacheStrategy.NONE)
        }.into(icon)}
        choose(chosen)
        contentDescription=(listOf(shownTitle,item.description)+details).joinToString(", ")
        setOnClickListener{action()}
        if(ui.nova)setOpenAction(ui.tr("Open","Открыть"),action)
    }
    fun setOpenAction(label:String,action:()->Unit){
        if(!ui.nova)return
        openButton.text=label;openButton.contentDescription="$label: ${title.text}";openButton.setOnClickListener{action()}
    }
}
