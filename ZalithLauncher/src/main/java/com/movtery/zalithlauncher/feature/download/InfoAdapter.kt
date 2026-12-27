package com.movtery.zalithlauncher.feature.download

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.flexbox.FlexboxLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.ItemDownloadInfoBinding
import com.movtery.zalithlauncher.event.value.DownloadPageEvent
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.ModInfoItem
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.fragment.DownloadModFragment
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismResourceRow
import com.movtery.zalithlauncher.utils.NumberWithUnits
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.stringutils.StringUtils
import net.kdt.pojavlaunch.Tools
import org.greenrobot.eventbus.EventBus
import org.jackhuang.hmcl.ui.versions.ModTranslations
import java.util.Collections
import java.util.Locale
import java.util.StringJoiner
import java.util.TimeZone
import java.util.WeakHashMap

class InfoAdapter(
    private val parentFragment: Fragment?,
    private val listener: CallSearchListener
) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val mViewHolderSet: MutableSet<ViewHolder> = Collections.newSetFromMap(WeakHashMap())
    private val modernHolders:MutableSet<ModernViewHolder> = Collections.newSetFromMap(WeakHashMap())
    private var mItems: MutableList<InfoItem> = ArrayList()
    var onPreview: ((InfoItem, () -> Unit) -> Unit)?=null
    private var selectedProject:String?=null

    override fun onCreateViewHolder(viewGroup: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layoutInflater = LayoutInflater.from(viewGroup.context)
        val view: View
        when (viewType) {
            VIEW_TYPE_MOD_ITEM -> {
                // Keep the classic binding unchanged; alternate style has its own compact result hierarchy.
                if(DesktopUi(viewGroup.context).modern)return ModernViewHolder(PrismResourceRow(viewGroup.context))
                return ViewHolder(ItemDownloadInfoBinding.inflate(LayoutInflater.from(viewGroup.context), viewGroup, false))
            }

            VIEW_TYPE_LOADING -> {
                // Create a new view, which is actually just the progress bar
                view = layoutInflater.inflate(R.layout.view_loading, viewGroup, false)
                return LoadingViewHolder(view)
            }

            else -> throw RuntimeException("Unimplemented view type!")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (getItemViewType(position)) {
            VIEW_TYPE_MOD_ITEM -> when(holder){
                is ModernViewHolder -> holder.bind(mItems[position])
                is ViewHolder -> holder.setStateLimited(mItems[position])
                else -> Unit
            }
            VIEW_TYPE_LOADING -> listener.loadMoreResult()
            else -> throw RuntimeException("Unimplemented view type!")
        }
    }

    override fun getItemCount(): Int {
        if (listener.isLastPage() || mItems.isEmpty()) return mItems.size
        return mItems.size + 1
    }

    override fun getItemViewType(position: Int): Int {
        if (position < mItems.size) return VIEW_TYPE_MOD_ITEM
        return VIEW_TYPE_LOADING
    }

    @SuppressLint("NotifyDataSetChanged")
    fun setItems(item: List<InfoItem>) {
        this.mItems.clear()
        this.mItems.addAll(item)
        notifyDataSetChanged()
    }

    /** Selection and preview use exactly the same callback path in both styles. */
    private fun selectResult(item:InfoItem,direct:Boolean=false){
        val fragment=parentFragment?:return
        val open={
            EventBus.getDefault().post(DownloadPageEvent.RecyclerEnableEvent(false))
            val model=ViewModelProvider(fragment.requireActivity())[InfoViewModel::class.java]
            // Preserve loader metadata for the preview; the install screen historically receives a copy.
            model.infoItem=item.copy()
            model.platformHelper=item.platform.helper.copy()
            ZHTools.swapFragmentWithAnim(fragment,DownloadModFragment::class.java,DownloadModFragment.TAG,null)
            Unit
        }
        selectedProject=item.projectId.toString()
        mViewHolderSet.forEach{holder->holder.binding.root.isSelected=holder.item?.projectId?.toString()==selectedProject}
        modernHolders.forEach{holder->holder.row.choose(holder.item?.projectId?.toString()==selectedProject)}
        val preview=onPreview
        if(preview!=null&&!direct)preview(item,open) else open()
    }

    inner class ModernViewHolder(val row:PrismResourceRow):RecyclerView.ViewHolder(row){
        internal var item:InfoItem?=null
        init{modernHolders.add(this)}
        fun bind(value:InfoItem){
            item=value
            val translated=ModTranslations.getTranslationsByRepositoryType(value.classify).getModByCurseForgeId(value.slug)
            val title=if(ZHTools.areaChecks("zh")) translated?.displayName?:value.title else value.title
            row.bind(value,title,value.projectId.toString()==selectedProject){selectResult(value)}
            row.setOpenAction(DesktopUi(row.context).tr("Versions","Версии")){selectResult(value,direct=true)}
        }
    }

    inner class ViewHolder(val binding: ItemDownloadInfoBinding) : RecyclerView.ViewHolder(binding.root) {
        private val mContext = binding.root.context
        internal var item: InfoItem? = null

        init {
            mViewHolderSet.add(this)
        }

        @SuppressLint("CheckResult")
        fun setStateLimited(item: InfoItem) {
            this.item = item
            binding.root.isSelected = selectedProject==item.projectId.toString()
            val mod = ModTranslations.getTranslationsByRepositoryType(item.classify)
                .getModByCurseForgeId(item.slug)

            binding.apply {
                parentFragment?.let {
                    root.setOnClickListener { selectResult(item) }
                }

                titleTextview.text =
                    if (ZHTools.areaChecks("zh")) {
                        mod?.displayName ?: item.title
                    } else {
                        item.title
                    }
                descriptionTextview.text = item.description
                platformImageview.setImageDrawable(getPlatformIcon(item.platform))
                platformTextview.text = item.platform.pName
                //设置类别
                categoriesLayout.removeAllViews()
                item.category.forEach { item ->
                    addCategoryView(categoriesLayout, mContext.getString(item.resNameID))
                }
                //设置标签
                tagsLayout.removeAllViews()

                val downloadCount = NumberWithUnits.formatNumberWithUnit(item.downloadCount, ZHTools.isEnglish(mContext))
                tagsLayout.addView(getTagTextView(mContext, R.string.download_info_downloads, downloadCount))

                item.author?.let {
                    val authorSJ = StringJoiner(", ")
                    for (s in it) {
                        authorSJ.add(s)
                    }
                    tagsLayout.addView(getTagTextView(mContext, R.string.download_info_author, authorSJ.toString()))
                }

                tagsLayout.addView(getTagTextView(mContext, R.string.download_info_date, StringUtils.formatDate(item.uploadDate, Locale.getDefault(), TimeZone.getDefault())))
                if (item is ModInfoItem) {
                    val modloaderSJ = StringJoiner(", ")
                    for (s in item.modloaders) {
                        modloaderSJ.add(s.loaderName)
                    }
                    val modloaderText = if (modloaderSJ.length() > 0) modloaderSJ.toString()
                    else mContext.getString(R.string.generic_unknown)
                    tagsLayout.addView(getTagTextView(mContext, R.string.download_info_modloader, modloaderText))
                }

                Glide.with(mContext).clear(thumbnailImageview)
                thumbnailImageview.setImageResource(R.drawable.dc_prism_centralmods)
                item.iconUrl?.apply {
                    Glide.with(mContext).load(this).apply {
                        if (!AllSettings.resourceImageCache.getValue()) diskCacheStrategy(DiskCacheStrategy.NONE)
                    }.into(thumbnailImageview)
                }
            }
            binding.tagsLayout
        }

        private fun getPlatformIcon(platform: Platform): Drawable? {
            return when (platform) {
                Platform.MODRINTH -> ContextCompat.getDrawable(mContext, R.drawable.ic_modrinth)
                Platform.CURSEFORGE -> ContextCompat.getDrawable(mContext, R.drawable.ic_curseforge)
            }
        }

        private fun addCategoryView(layout: FlexboxLayout, text: String) {
            val textView = createCategoryView(mContext)
            textView.text = text
            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Tools.dpToPx(9F))
            layout.addView(textView)
        }
    }

    /**
     * The view holder used to hold the progress bar at the end of the list
     */
    private class LoadingViewHolder(view: View) : RecyclerView.ViewHolder(view)

    /**
     * @see com.movtery.zalithlauncher.ui.fragment.download.AbstractResourceDownloadFragment
     */
    interface CallSearchListener {
        /**
         * 用于判定当前搜索结果是否为最后一页
         * 如果是最后一页，那么将不再展示加载视图，也不会请求搜索更多结果
         */
        fun isLastPage(): Boolean

        /**
         * 请求加载更多结果
         */
        fun loadMoreResult()
    }

    companion object {
        private const val VIEW_TYPE_MOD_ITEM = 0
        private const val VIEW_TYPE_LOADING = 1

        @JvmStatic
        fun createCategoryView(context: Context): TextView {
            return TextView(context).apply {
                id = View.generateViewId()
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = context.resources.getDimensionPixelSize(R.dimen._4sdp)
                    val verticalMargin = context.resources.getDimensionPixelSize(R.dimen._1sdp)
                    topMargin = verticalMargin
                    bottomMargin = verticalMargin
                }
                background = ContextCompat.getDrawable(context, R.drawable.background_mod_category)
            }
        }

        @JvmStatic
        fun getTagTextView(context: Context, string: Int, value: String): TextView {
            val textView = TextView(context)
            textView.text = StringUtils.insertSpace(context.getString(string), value)
            val layoutParams = FlexboxLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            layoutParams.setMargins(0, 0, Tools.dpToPx(10f).toInt(), 0)
            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Tools.dpToPx(9F))
            textView.layoutParams = layoutParams
            return textView
        }
    }
}
