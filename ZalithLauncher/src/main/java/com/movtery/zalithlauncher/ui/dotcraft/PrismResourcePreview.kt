package com.movtery.zalithlauncher.ui.dotcraft
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import com.movtery.zalithlauncher.R
import com.bumptech.glide.Glide
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.item.ModInfoItem
import com.movtery.zalithlauncher.setting.AllSettings
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.movtery.zalithlauncher.utils.NumberWithUnits
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.stringutils.StringUtils
import java.util.Locale
import java.util.TimeZone
import com.movtery.zalithlauncher.feature.download.item.InfoItem

/** Preview side of the mod/resource browser. The open action is Zalith's original download/version chooser. */
class PrismResourcePreview(context:Context):LinearLayout(context){
    val ui=DesktopUi(context)
    private val details=ui.col()
    private val open=ui.button(if(ui.modern)ui.tr("Choose version","Выбрать версию") else ui.tr("Select version for download","Выбрать версию для загрузки"),ui.modern){}
    init{
        orientation=VERTICAL;background=if(ui.modern)ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_ELEVATED,10) else ui.box(DesktopUi.TABLE,DesktopUi.EDGE)
        setPadding(ui.dp(12),ui.dp(10),ui.dp(12),ui.dp(10))
        addView(ui.scrolling(details),LayoutParams(-1,0,1f))
        addView(open,LayoutParams(-1,ui.dp(if(ui.modern)46 else 42)).apply{if(ui.modern)topMargin=ui.dp(8)})
        showEmpty()
    }
    companion object{
        fun install(binding:com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding,showFilters:Boolean=false):PrismResourcePreview {
            val p=PrismResourcePreview(binding.root.context)
            PrismResourceBrowserAppearance.apply(binding)
            binding.operateLayout.addView(p,androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(0,0).apply{startToStart=0;endToEnd=0;topToTop=0;bottomToBottom=0})
            binding.operateMainLayout.visibility=if(showFilters)View.VISIBLE else View.GONE;p.visibility=if(showFilters)View.GONE else View.VISIBLE
            binding.filterToggle.isSelected=showFilters
            binding.filterToggle.setOnClickListener{
                val showing=binding.operateMainLayout.visibility==View.VISIBLE
                binding.operateMainLayout.visibility=if(showing)View.GONE else View.VISIBLE
                p.visibility=if(showing)View.VISIBLE else View.GONE
                binding.filterToggle.isSelected=!showing
                if(p.ui.modern){
                    binding.filterToggle.background=p.ui.commandBox(!showing)
                    binding.filterToggle.setTextColor(if(showing)DesktopUi.TEXT else DesktopUi.MODERN_INK)
                }
            }
            return p
        }
    }
    fun showEmpty(){details.removeAllViews();details.addView(ui.emptyState(ui.tr("Select a result to see its details","Выберите результат для просмотра сведений")),LayoutParams(-1,-2));open.isEnabled=false;open.visibility=GONE}
    fun show(item:InfoItem,action:()->Unit){
        details.removeAllViews()
        val heading=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        val icon=ImageView(context).apply{setImageResource(R.drawable.dc_prism_centralmods);scaleType=ImageView.ScaleType.FIT_CENTER}
        item.iconUrl?.let{Glide.with(context).load(it).apply{if(!AllSettings.resourceImageCache.getValue())diskCacheStrategy(DiskCacheStrategy.NONE)}.into(icon)}
        heading.addView(icon,LayoutParams(ui.dp(42),ui.dp(42)).apply{marginEnd=ui.dp(8)})
        heading.addView(ui.text(item.title,16,DesktopUi.TEXT,true).apply{maxLines=3},LayoutParams(0,-2,1f))
        if(ui.modern)details.addView(ui.text(ui.tr("PROJECT","ПРОЕКТ"),10,DesktopUi.MUTED,true).apply{setPadding(0,0,0,ui.dp(8))})
        details.addView(heading,LayoutParams(-1,-2))
        ui.line(details,item.author?.joinToString(", ").orEmpty())
        ui.rule(details)
        val provider=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        provider.addView(ImageView(context).apply{setImageResource(if(item.platform==Platform.MODRINTH)R.drawable.ic_modrinth else R.drawable.ic_curseforge)},LayoutParams(ui.dp(19),ui.dp(19)).apply{marginEnd=ui.dp(6)})
        provider.addView(ui.text(item.platform.pName,13,DesktopUi.BLUE,true))
        if(ui.modern){provider.background=ui.box(DesktopUi.MODERN_ELEVATED,DesktopUi.MODERN_ELEVATED,6);provider.setPadding(ui.dp(7),ui.dp(5),ui.dp(7),ui.dp(5))}
        details.addView(provider)
        val count=NumberWithUnits.formatNumberWithUnit(item.downloadCount,ZHTools.isEnglish(context))
        ui.line(details,ui.tr("Downloads: $count","Загрузок: $count"))
        ui.line(details,ui.tr("Updated: ","Обновлено: ")+StringUtils.formatDate(item.uploadDate,Locale.getDefault(),TimeZone.getDefault()))
        if(item is ModInfoItem)ui.line(details,item.modloaders.joinToString(", "){it.loaderName})
        ui.rule(details)
        details.addView(ui.text(item.description,13).apply{gravity=Gravity.TOP or Gravity.START;setPadding(ui.dp(4),ui.dp(8),ui.dp(4),ui.dp(8));setTextIsSelectable(true)})
        open.visibility=VISIBLE;open.isEnabled=true;open.setOnClickListener{action()}
    }
}
