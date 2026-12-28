package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.download.enums.Classify
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ModInfoItem
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.utils.NumberWithUnits
import com.movtery.zalithlauncher.utils.ZHTools
import java.text.NumberFormat
import java.util.Locale

/** Locale-aware compact counts. Russian is not Chinese: group by powers of 1000. */
internal object NovaDownloadCount {
    fun format(number:Long,locale:Locale):String {
        val n=number.coerceAtLeast(0)
        val russian=locale.language=="ru"
        val (divisor,unit)=when{
            n>=1_000_000_000L->1_000_000_000L to if(russian)"млрд" else "B"
            n>=1_000_000L->1_000_000L to if(russian)"млн" else "M"
            n>=1_000L->1_000L to if(russian)"тыс." else "K"
            else->1L to ""
        }
        val nf=NumberFormat.getNumberInstance(locale).apply{maximumFractionDigits=if(divisor==1L)0 else 1;isGroupingUsed=false}
        return nf.format(n.toDouble()/divisor)+(if(unit.isBlank())"" else " $unit")
    }
}
/** Alternate modern result row; real provider, project and loader metadata. */
class PrismResourceRow(context:Context):LinearLayout(context){
    private val ui=DesktopUi(context)
    private val icon=ImageView(context)
    private val title=ui.text("",14,DesktopUi.TEXT,true)
    private val summary=ui.text("",12,DesktopUi.MUTED)
    private val meta=ui.text("",11,DesktopUi.MUTED)
    private val sourceLabel=ui.text("",10,DesktopUi.MUTED)
    private val preview=ImageView(context).apply{
        scaleType=ImageView.ScaleType.CENTER_CROP;visibility=GONE
        background=ui.modernBox(DesktopUi.NOVA_BG,8,DesktopUi.NOVA_EDGE);clipToOutline=true
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var previewUrl:String?=null
    private var loadedPreview:String?=null
    private var previewFailed=false
    private val source=ImageView(context)
    private val marker=ui.text("›",16,DesktopUi.MUTED)
    private val openButton=ui.button(ui.tr("Open","Открыть"),!ui.nova){}
    init{
        orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;isFocusable=true;isClickable=true
        minimumHeight=ui.dp(if(ui.nova)72 else 60)
        setPadding(ui.dp(if(ui.nova)12 else 10),ui.dp(7),ui.dp(10),ui.dp(7))
        layoutParams=RecyclerView.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(if(ui.nova)6 else 1)}
        icon.scaleType=ImageView.ScaleType.FIT_CENTER
        icon.background=if(ui.nova)ui.modernBox(DesktopUi.NOVA_BG,8,DesktopUi.NOVA_EDGE)else null
        icon.clipToOutline=true;icon.setPadding(ui.dp(if(ui.nova)3 else 2),ui.dp(if(ui.nova)3 else 2),ui.dp(if(ui.nova)3 else 2),ui.dp(if(ui.nova)3 else 2))
        addView(icon,LayoutParams(ui.dp(if(ui.nova)48 else 40),ui.dp(if(ui.nova)48 else 40)).apply{marginEnd=ui.dp(11)})
        val labels=ui.col()
        listOf(title,summary,meta).forEach{
            it.maxLines=1;it.ellipsize=TextUtils.TruncateAt.END;it.isClickable=false;it.isFocusable=false
        }
        listOf(title,summary).forEach{labels.addView(it,LayoutParams(-1,-2).apply{bottomMargin=ui.dp(3)})}
        source.scaleType=ImageView.ScaleType.FIT_CENTER
        if(ui.nova){
            val info=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
            info.addView(source,LayoutParams(ui.dp(12),ui.dp(12)).apply{marginEnd=ui.dp(5)})
            info.addView(sourceLabel,LayoutParams(-2,-2).apply{marginEnd=ui.dp(8)})
            info.addView(meta,LayoutParams(0,-2,1f))
            labels.addView(info,LayoutParams(-1,-2))
        }else labels.addView(meta,LayoutParams(-1,-2))
        title.maxLines=2
        addView(labels,LayoutParams(0,-2,1f))
        if(!ui.nova)addView(source,LayoutParams(ui.dp(18),ui.dp(18)).apply{marginStart=ui.dp(5)})
        marker.gravity=Gravity.CENTER
        if(ui.nova){
            addView(preview,LayoutParams(ui.dp(116),ui.dp(58)).apply{marginStart=ui.dp(10);marginEnd=ui.dp(3)})
            openButton.textSize=12f;openButton.setPadding(ui.dp(12),0,ui.dp(12),0)
            openButton.setTextColor(ui.accent);ui.buttonIcon(openButton,R.drawable.nova_chevron)
            openButton.background=ui.commandBox(false)
            addView(openButton,LayoutParams(-2,ui.dp(44)).apply{marginStart=ui.dp(7)})
        }else addView(marker,LayoutParams(ui.dp(22),-2).apply{marginStart=ui.dp(4)})
        listOf(icon,source,marker).forEach{it.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
        labels.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        choose(false)
    }
    fun choose(chosen:Boolean){
        isSelected=chosen
        background=if(ui.nova)ui.novaSelection(chosen,DesktopUi.NOVA_ROW,true)else ui.flatRow(chosen,DesktopUi.MODERN_SURFACE)
        marker.text=if(chosen)"✓" else "›";marker.setTextColor(if(chosen)ui.accent else DesktopUi.MUTED)
    }
    fun bind(item:InfoItem,shownTitle:String,chosen:Boolean,action:()->Unit){
        title.text=shownTitle;summary.text=item.description
        if(ui.nova){
            Glide.with(context).clear(preview);preview.setImageDrawable(null);loadedPreview=null;previewFailed=false
            previewUrl=item.galleryPreviewUrl?.takeIf{item.classify in setOf(Classify.RESOURCE_PACK,Classify.SHADER_PACK,Classify.MODPACK,Classify.WORLD)}
            preview.visibility=GONE
            requestLayout()
        }
        summary.visibility=if(item.description.isBlank())GONE else VISIBLE
        val count=if(ui.nova)NovaDownloadCount.format(item.downloadCount,context.resources.configuration.locales[0])else NumberWithUnits.formatNumberWithUnit(item.downloadCount,ZHTools.isEnglish(context))
        val author=item.author?.joinToString(", ").orEmpty()
        val loaders=(item as? ModInfoItem)?.modloaders?.joinToString(", "){it.loaderName}.orEmpty()
        val category=if(ui.nova)item.category.asSequence().filter{it.classify==item.classify}.take(2).map{context.getString(it.resNameID)}.joinToString(", ")else ""
        val details=listOf(author,ui.tr("Downloads: $count","Загрузок: $count"),loaders,category,item.platform.pName).filter{it.isNotBlank()}
        meta.text=if(ui.nova)details.dropLast(1).joinToString("  ·  ")else details.joinToString("  ·  ")
        sourceLabel.text=item.platform.pName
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
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        if(ui.nova){
            val url=previewUrl
            val show=url!=null&&!previewFailed&&MeasureSpec.getSize(widthMeasureSpec)>=ui.dp(580)
            preview.visibility=if(show)VISIBLE else GONE
            if(show&&url!=loadedPreview){
                loadedPreview=url
                Glide.with(context).load(url).centerCrop().override(ui.dp(232),ui.dp(116)).apply{
                    if(!AllSettings.resourceImageCache.getValue())diskCacheStrategy(DiskCacheStrategy.NONE)
                }.listener(object:RequestListener<Drawable>{
                    override fun onLoadFailed(e:GlideException?,model:Any?,target:Target<Drawable>,isFirstResource:Boolean):Boolean{
                        if(previewUrl==url){previewFailed=true;preview.post{if(previewUrl==url&&previewFailed){preview.visibility=GONE;requestLayout()}}}
                        return false
                    }
                    override fun onResourceReady(resource:Drawable,model:Any,target:Target<Drawable>?,dataSource:DataSource,isFirstResource:Boolean)=false
                }).into(preview)
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
    fun setOpenAction(label:String,action:()->Unit){
        if(!ui.nova)return
        openButton.text=label;openButton.contentDescription="$label: ${title.text}";openButton.setOnClickListener{action()}
    }
}
