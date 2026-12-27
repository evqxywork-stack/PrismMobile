package com.movtery.zalithlauncher.ui.subassembly.modlist

import android.annotation.SuppressLint
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.download.enums.ModLoader
import com.movtery.zalithlauncher.feature.version.VersionsManager
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismDownloadRow

/** Minecraft/loader groups retain the real provider's file adapters. Selection is explicit. */
class ModListAdapter(private val fragment:ModListFragment, private val mData:MutableList<ModListItemBean>?) :
    RecyclerView.Adapter<ModListAdapter.InnerHolder>() {
    private var selected=-1
    override fun onCreateViewHolder(parent:ViewGroup,viewType:Int)=InnerHolder(PrismDownloadRow(parent.context))
    override fun onBindViewHolder(holder:InnerHolder,position:Int){
        val item=mData!![position]
        val ui=DesktopUi(holder.row.context)
        val loader=item.modloader?.loaderName ?: ui.tr("Not specified","Не указан")
        val n=item.getAdapter().itemCount
        val matched=if(item.isAdapt) ui.tr("Compatible with current instance","Подходит текущей сборке") else ""
        holder.row.bind(item.title,loader+"   ·   "+ui.tr("Files: $n","Файлов: $n"),matched,
            when(item.modloader){
                ModLoader.FORGE->R.drawable.ic_anvil
                ModLoader.NEOFORGE->R.drawable.ic_neoforge
                ModLoader.FABRIC->R.drawable.ic_fabric
                ModLoader.QUILT->R.drawable.ic_quilt
                else->R.drawable.ic_minecraft
            },position==selected,position){
            val old=selected;selected=holder.bindingAdapterPosition
            if(selected==RecyclerView.NO_POSITION)return@bind
            if(old>=0)notifyItemChanged(old)
            notifyItemChanged(selected)
            fragment.selectDownloadGroup(item.getAdapter(),item.title+"  ·  "+loader)
        }
    }
    override fun getItemCount()=mData?.size ?: 0
    @SuppressLint("NotifyDataSetChanged")
    fun updateData(newData:List<ModListItemBean>?){
        mData?.clear();newData?.let{mData?.addAll(it)}
        selected=-1; notifyDataSetChanged()
    }
    val data:List<ModListItemBean>? get()=mData
    class InnerHolder(val row:PrismDownloadRow):RecyclerView.ViewHolder(row)
}
