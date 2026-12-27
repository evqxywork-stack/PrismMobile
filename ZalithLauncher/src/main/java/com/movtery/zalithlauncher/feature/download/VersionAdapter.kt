package com.movtery.zalithlauncher.feature.download

import android.content.Context
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.download.enums.VersionType
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ModLikeVersionItem
import com.movtery.zalithlauncher.feature.download.item.ModVersionItem
import com.movtery.zalithlauncher.feature.download.item.VersionItem
import com.movtery.zalithlauncher.feature.download.platform.AbstractPlatformHelper
import com.movtery.zalithlauncher.ui.dialog.ModDependenciesDialog
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismDownloadRow
import com.movtery.zalithlauncher.utils.NumberWithUnits.Companion.formatNumberWithUnit
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.stringutils.StringUtils
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import java.util.Locale
import java.util.TimeZone

class VersionAdapter(private val infoItem:InfoItem,private val platformHelper:AbstractPlatformHelper,mData:List<VersionItem>?) :
    RecyclerView.Adapter<VersionAdapter.InnerHolder>() {
    private val data=mData.orEmpty().sortedByDescending{it.uploadDate}
    private var selected=-1
    var onSelection:((VersionItem)->Unit)?=null
    override fun onCreateViewHolder(parent:ViewGroup,viewType:Int)=InnerHolder(PrismDownloadRow(parent.context))
    override fun onBindViewHolder(holder:InnerHolder,position:Int){
        val version=data[position];val ctx=holder.row.context
        val ui=DesktopUi(ctx)
        val type=ctx.getString(when(version.versionType){VersionType.RELEASE->R.string.generic_release;VersionType.BETA->R.string.generic_beta;VersionType.ALPHA->R.string.generic_alpha})
        val date=StringUtils.formatDate(version.uploadDate,Locale.getDefault(),TimeZone.getDefault())
        val count=formatNumberWithUnit(version.downloadCount,ZHTools.isEnglish(ctx))
        val loaders=(version as? ModLikeVersionItem)?.modloaders?.joinToString(", "){it.loaderName}.orEmpty()
        holder.row.bind(version.title, listOf(type, date,ui.tr("Downloads: $count","Загрузок: $count"),loaders).filter{it.isNotBlank()}.joinToString("   ·   "),
            version.fileName,when(version.versionType){VersionType.BETA->R.drawable.ic_download_beta;VersionType.ALPHA->R.drawable.ic_download_alpha;VersionType.RELEASE->R.drawable.ic_download_release},
            selected==position,position){
            val old=selected;selected=holder.bindingAdapterPosition
            if(selected==RecyclerView.NO_POSITION)return@bind
            if(old>=0)notifyItemChanged(old);notifyItemChanged(selected)
            onSelection?.invoke(data[selected])
        }
    }
    override fun getItemCount()=data.size
    fun selectedItem():VersionItem?=data.getOrNull(selected)
    fun installSelected(context:Context){
        val version=selectedItem()?:return
        val doInstall={
            platformHelper.install(context,infoItem,version){key->
                val active=ProgressKeeper.containsProgress(key)
                if(active)Toast.makeText(context,R.string.tasks_ongoing,Toast.LENGTH_SHORT).show()
                active
            }
        }
        if(version is ModVersionItem && version.dependencies.isNotEmpty())
            ModDependenciesDialog(context,infoItem,version.dependencies){doInstall()}.show()
        else doInstall()
    }
    class InnerHolder(val row:PrismDownloadRow):RecyclerView.ViewHolder(row)
}
