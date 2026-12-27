package com.movtery.zalithlauncher.ui.fragment.download.resource

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.LayoutAnimationController
import android.widget.Button
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.OnScrollListener
import com.movtery.anim.AnimPlayer
import com.movtery.anim.animations.Animations
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.FragmentDownloadResourceBinding
import com.movtery.zalithlauncher.event.value.DownloadPageEvent
import com.movtery.zalithlauncher.event.value.DownloadPageEvent.PageSwapEvent.Companion.IN
import com.movtery.zalithlauncher.event.value.DownloadPageEvent.PageSwapEvent.Companion.OUT
import com.movtery.zalithlauncher.feature.download.Filters
import com.movtery.zalithlauncher.feature.download.InfoAdapter
import com.movtery.zalithlauncher.feature.download.SelfReferencingFuture
import com.movtery.zalithlauncher.feature.download.enums.Category
import com.movtery.zalithlauncher.feature.download.enums.Classify
import com.movtery.zalithlauncher.feature.download.enums.ModLoader
import com.movtery.zalithlauncher.feature.download.enums.Platform
import com.movtery.zalithlauncher.feature.download.enums.Sort
import com.movtery.zalithlauncher.feature.download.item.InfoItem
import com.movtery.zalithlauncher.feature.download.item.SearchResult
import com.movtery.zalithlauncher.feature.download.platform.PlatformNotSupportedException
import com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeApi
import com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeCredentials
import com.movtery.zalithlauncher.feature.download.platform.curseforge.CurseForgeUi
import com.movtery.zalithlauncher.feature.log.Logging
import com.movtery.zalithlauncher.task.TaskExecutors
import com.movtery.zalithlauncher.ui.dialog.SelectVersionDialog
import com.movtery.zalithlauncher.ui.fragment.FragmentWithAnim
import com.movtery.zalithlauncher.ui.subassembly.adapter.ObjectSpinnerAdapter
import com.movtery.zalithlauncher.ui.subassembly.versionlist.VersionSelectedListener
import com.movtery.zalithlauncher.utils.ZHTools
import com.movtery.zalithlauncher.utils.anim.AnimUtils.Companion.setVisibilityAnim
import com.skydoves.powerspinner.PowerSpinnerView
import net.kdt.pojavlaunch.Tools
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import java.util.concurrent.Future

abstract class AbstractResourceDownloadFragment(
    private val parentFragment: Fragment?,
    private val classify: Classify,
    private val categoryList: List<Category>,
    private val showModloader: Boolean,
    private val recommendedPlatform: Platform = Platform.CURSEFORGE
) : FragmentWithAnim(R.layout.fragment_download_resource) {
    private lateinit var binding: FragmentDownloadResourceBinding
    private var refreshProviderButtons:(()->Unit)?=null
    private var dotcraftPreview:com.movtery.zalithlauncher.ui.dotcraft.PrismResourcePreview?=null

    private lateinit var mPlatformAdapter: ObjectSpinnerAdapter<Platform>
    private lateinit var mSortAdapter: ObjectSpinnerAdapter<Sort>
    private lateinit var mCategoryAdapter: ObjectSpinnerAdapter<Category>
    private lateinit var mModLoaderAdapter: ObjectSpinnerAdapter<ModLoader>
    private var mCurrentPlatform: Platform = Platform.MODRINTH
    private val mFilters: Filters = Filters()
    private var searchedFilters: Filters = Filters()
    private var searchedPlatform: Platform = Platform.MODRINTH
    private fun Filters.snapshot()=Filters().also{copy->
        copy.name=name;copy.mcVersion=mcVersion;copy.modloader=modloader;copy.sort=sort;copy.category=category
    }

    private val mInfoAdapter = InfoAdapter(parentFragment,
        object : InfoAdapter.CallSearchListener {
            override fun isLastPage() = mLastPage

            override fun loadMoreResult() {
                mTaskInProgress?.let { return }
                mTaskInProgress = SelfReferencingFuture(SearchApiTask(mCurrentResult,searchedFilters.snapshot(),searchedPlatform))
                    .startOnExecutor(TaskExecutors.getDefault())
            }
        })

    private var mTaskInProgress: Future<*>? = null
    private var mCurrentResult: SearchResult? = null
    protected var mLastPage = false

    abstract fun initInstallButton(installButton: Button)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentDownloadResourceBinding.inflate(layoutInflater)
        mCurrentPlatform = if (parentFragment?.arguments?.getString("dotcraft_provider") == "CURSEFORGE") Platform.CURSEFORGE else Platform.MODRINTH

        mPlatformAdapter = ObjectSpinnerAdapter(binding.platformSpinner) { platform -> platform.pName }
        mSortAdapter = ObjectSpinnerAdapter(binding.sortSpinner) { sort -> getString(sort.resNameID) }
        mCategoryAdapter = ObjectSpinnerAdapter(binding.categorySpinner) { category -> getString(category.resNameID) }
        mModLoaderAdapter = ObjectSpinnerAdapter(binding.modloaderSpinner) { modloader ->
            if (modloader == ModLoader.ALL) getString(R.string.generic_all)
            else modloader.loaderName
        }

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.apply {
            recyclerView.apply {
                layoutManager = LinearLayoutManager(requireContext())
                layoutAnimation = if(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).modern)null else LayoutAnimationController(
                    AnimationUtils.loadAnimation(requireContext(), R.anim.fade_downwards)
                )
                if(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).modern)itemAnimator=null
                addOnScrollListener(object : OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        val lm = layoutManager as LinearLayoutManager
                        val lastPosition = lm.findLastVisibleItemPosition()
                        setVisibilityAnim(backToTop, lastPosition >= 12)
                    }
                })
                adapter = mInfoAdapter
            }

            backToTop.setOnClickListener { recyclerView.smoothScrollToPosition(0) }

            searchView.setOnClickListener { search() }
            nameEdit.doAfterTextChanged { text ->
                mFilters.name = text?.toString() ?: ""
            }
            nameEdit.setOnEditorActionListener { _, _, _ ->
                search()
                nameEdit.clearFocus()
                false
            }

            // 打开版本选择弹窗
            selectedMcVersionView.setOnClickListener {
                val selectVersionDialog = SelectVersionDialog(requireContext())
                selectVersionDialog.setOnVersionSelectedListener(object : VersionSelectedListener() {
                    override fun onVersionSelected(version: String?) {
                        selectedMcVersionView.text = version
                        mFilters.mcVersion = version
                        selectVersionDialog.dismiss()
                    }
                })
                selectVersionDialog.show()
            }
            selectedMcVersionView.setOnLongClickListener {
                selectedMcVersionView.text = null
                mFilters.mcVersion = null
                true
            }
        }

        // 初始化 Spinner
        mPlatformAdapter.setItems(Platform.entries)
        mSortAdapter.setItems(Sort.entries)
        mCategoryAdapter.setItems(categoryList)
        mModLoaderAdapter.setItems(ModLoader.entries)

        binding.apply {
            initInstallButton(binding.installButton)

            setSpinner(platformSpinner, mPlatformAdapter)
            setSpinnerListener<Platform>(platformSpinner) {
                if (mCurrentPlatform == it) return@setSpinnerListener
                mCurrentPlatform = it
                refreshProviderButtons?.invoke()
                if (it == Platform.CURSEFORGE && !CurseForgeCredentials.isConfigured()) {
                    onCurseForgeError(R.string.cf_not_configured)
                    CurseForgeUi.chooseWithoutKey(requireContext()) { if (isAdded && mCurrentPlatform == Platform.CURSEFORGE) search() }
                } else search()
            }

            setSpinner(sortSpinner, mSortAdapter)
            setSpinnerListener<Sort>(sortSpinner) { mFilters.sort = it }

            setSpinner(categorySpinner, mCategoryAdapter)
            setSpinnerListener<Category>(binding.categorySpinner) { mFilters.category = it }

            modloaderLayout.visibility = if (showModloader) {
                setSpinner(modloaderSpinner, mModLoaderAdapter)
                setSpinnerListener<ModLoader>(modloaderSpinner) {
                    mFilters.modloader = it.takeIf { loader -> loader != ModLoader.ALL }
                }
                View.VISIBLE
            } else {
                mFilters.modloader = null
                View.GONE
            }

            initSpinnerIndex()

            reset.setOnClickListener {
                nameEdit.setText("")
                initSpinnerIndex()
                binding.selectedMcVersionView.text = null
                mFilters.mcVersion = null
            }

            returnButton.setOnClickListener { ZHTools.onBackPressed(requireActivity()) }
        }

        val preview=com.movtery.zalithlauncher.ui.dotcraft.PrismResourcePreview.install(binding)
        dotcraftPreview=preview
        binding.applyBrowserFilters.setOnClickListener {
            closeSpinner()
            binding.operateMainLayout.visibility=View.GONE
            preview.visibility=View.VISIBLE
            binding.filterToggle.isSelected=false
            if(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).modern){
                binding.filterToggle.background=com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).commandBox(false)
                binding.filterToggle.setTextColor(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.TEXT)
            }
            search()
        }
        val ui=com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext())
        binding.loadingLayout.background=ui.box(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.TABLE,com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.EDGE,2)
        binding.statusText.background=ui.clickBox(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.TABLE,com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.EDGE)
        binding.operateMainLayout.setBackgroundColor(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.TABLE)
        binding.searchView.background=ui.clickBox(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.SELECT,com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.BLUE)
        if(ui.modern)com.movtery.zalithlauncher.ui.dotcraft.PrismResourceBrowserAppearance.apply(binding)
        if(ui.nova)refreshProviderButtons=com.movtery.zalithlauncher.ui.dotcraft.PrismResourceBrowserAppearance.providers(binding,{mCurrentPlatform}){provider->
            if(provider!=mCurrentPlatform)mPlatformAdapter.notifyItemSelected(provider.ordinal)
        }
        mInfoAdapter.onPreview={item,open->
            binding.operateMainLayout.visibility=View.GONE;preview.visibility=View.VISIBLE
            binding.filterToggle.isSelected=false
            if(ui.modern){binding.filterToggle.background=ui.commandBox(false);binding.filterToggle.setTextColor(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi.TEXT)}
            preview.show(item,open)
        }
        checkSearch()
    }

    private fun setSpinner(spinner: PowerSpinnerView, adapter: ObjectSpinnerAdapter<*>) {
        spinner.apply {
            setSpinnerAdapter(adapter)
            setIsFocusable(true)
            lifecycleOwner = this@AbstractResourceDownloadFragment
        }
    }

    private fun initSpinnerIndex() {
        binding.apply {
            platformSpinner.selectItemByIndex(mCurrentPlatform.ordinal)
            sortSpinner.selectItemByIndex(0)
            categorySpinner.selectItemByIndex(0)
            if (showModloader) modloaderSpinner.selectItemByIndex(0)
        }
    }

    override fun onStart() {
        super.onStart()
        EventBus.getDefault().register(this)
    }

    override fun onStop() {
        closeSpinner()
        super.onStop()
        EventBus.getDefault().unregister(this)
    }

    override fun onDestroyView() {
        mTaskInProgress?.cancel(true)
        mTaskInProgress=null
        mInfoAdapter.onPreview=null
        dotcraftPreview=null
        refreshProviderButtons=null
        super.onDestroyView()
    }

    private fun onSearchFinished() {
        binding.apply {
            setStatusText(false)
            setLoadingLayout(false)
            setRecyclerView(true)
        }
    }

    private fun onSearchError(error: Int) {
        binding.apply {
            val message=when (error) {
                ERROR_INTERNAL -> getString(R.string.download_search_failed)
                ERROR_PLATFORM_NOT_SUPPORTED -> getString(R.string.download_search_platform_not_supported)
                else -> getString(R.string.download_search_no_result)
            }
            val change=error != ERROR_INTERNAL
            statusText.text=message+"\n\n"+getString(if(change)R.string.prism_browser_change_filters else R.string.prism_browser_retry)
            statusText.setOnClickListener {
                if(change){binding.operateMainLayout.visibility=View.VISIBLE;dotcraftPreview?.visibility=View.GONE;if(com.movtery.zalithlauncher.ui.dotcraft.PrismAppearance.isNova(requireContext()))binding.root.setInspectorVisible(true)}
                else search()
            }
        }
        setLoadingLayout(false)
        setRecyclerView(false)
        setStatusText(true)
    }

    override fun slideIn(animPlayer: AnimPlayer) {
        if(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).nova)return
        binding.apply {
            animPlayer.apply(AnimPlayer.Entry(operateLayout, Animations.BounceInLeft))
                .apply(AnimPlayer.Entry(downloadLayout, Animations.BounceInDown))
        }
    }

    override fun slideOut(animPlayer: AnimPlayer) {
        if(com.movtery.zalithlauncher.ui.dotcraft.DesktopUi(requireContext()).nova)return
        binding.apply {
            animPlayer.apply(AnimPlayer.Entry(operateLayout, Animations.FadeOutRight))
                .apply(AnimPlayer.Entry(downloadLayout, Animations.FadeOutUp))
        }
    }

    private fun setStatusText(shouldShow: Boolean) {
        setVisibilityAnim(binding.statusText, shouldShow)
    }

    private fun setLoadingLayout(shouldShow: Boolean) {
        setVisibilityAnim(binding.loadingLayout, shouldShow)
    }

    private fun setRecyclerView(shouldShow: Boolean) {
        binding.apply {
            recyclerView.visibility = if (shouldShow) View.VISIBLE else View.GONE
            if (shouldShow) recyclerView.scheduleLayoutAnimation()
        }
    }

    private fun <E> setSpinnerListener(spinnerView: PowerSpinnerView, func: (E) -> Unit) {
        spinnerView.setOnSpinnerItemSelectedListener<E> { _, _, _, newItem -> func(newItem) }
    }

    private fun closeSpinner() {
        binding.platformSpinner.dismiss()
        binding.sortSpinner.dismiss()
        binding.categorySpinner.dismiss()
        binding.modloaderSpinner.dismiss()
    }

    /**
     * 清除上一次的搜索状态，然后执行搜索
     */
    private fun onCurseForgeError(text: Int) {
        mTaskInProgress?.cancel(true)
        mTaskInProgress = null
        mInfoAdapter.setItems(MOD_ITEMS_EMPTY)
        mLastPage = true
        binding.statusText.text = getString(text)
        setLoadingLayout(false)
        setRecyclerView(false)
        setStatusText(true)
        binding.statusText.setOnClickListener {
            if (mCurrentPlatform == Platform.CURSEFORGE) CurseForgeUi.chooseWithoutKey(requireContext()) {
                if (isAdded) search()
            }
        }
    }

    private fun search() {
        binding.statusText.setOnClickListener(null)
        if (mCurrentPlatform == Platform.CURSEFORGE && !CurseForgeCredentials.isConfigured()) {
            onCurseForgeError(R.string.cf_not_configured)
            CurseForgeUi.chooseWithoutKey(requireContext()) { if (isAdded) search() }
            return
        }
        dotcraftPreview?.showEmpty()
        setStatusText(false)
        setRecyclerView(false)
        setLoadingLayout(true)
        binding.recyclerView.scrollToPosition(0)

        if (mTaskInProgress != null) {
            mTaskInProgress!!.cancel(true)
            mTaskInProgress = null
        }
        this.mLastPage = false
        mCurrentResult=null
        searchedFilters=mFilters.snapshot()
        searchedPlatform=mCurrentPlatform
        mTaskInProgress = SelfReferencingFuture(SearchApiTask(null,searchedFilters.snapshot(),searchedPlatform))
            .startOnExecutor(TaskExecutors.getDefault())
    }

    /**
     * 检查当前适配器内的item数量是否为0，如果是，那么执行搜索
     */
    private fun checkSearch() {
        if (mInfoAdapter.itemCount == 0) search()
    }

    @Subscribe
    fun event(event: DownloadPageEvent.RecyclerEnableEvent) {
        binding.recyclerView.isEnabled = event.enable
        closeSpinner()
    }

    @Subscribe
    fun event(event: DownloadPageEvent.PageSwapEvent) {
        closeSpinner()

        if (event.index == classify.type) {
            when (event.classify) {
                IN -> slideIn()
                OUT -> slideOut()
                else -> {}
            }
        }
    }

    @Subscribe
    fun event(event: DownloadPageEvent.PageDestroyEvent) {
        closeSpinner()
    }

    private inner class SearchApiTask(
        private val mPreviousResult: SearchResult?,
        private val requestFilters: Filters,
        private val requestPlatform: Platform
    ) : SelfReferencingFuture.FutureInterface {

        override fun run(myFuture: Future<*>) {
            runCatching {
                val result: SearchResult? = requestPlatform.helper.search(classify, requestFilters, mPreviousResult ?: SearchResult())

                TaskExecutors.runInUIThread {
                    if (myFuture.isCancelled||!isAdded||view==null) return@runInUIThread
                    mTaskInProgress = null

                    when {
                        result == null -> {
                            onSearchError(ERROR_INTERNAL)
                        }
                        result.isLastPage -> {
                            if (result.infoItems.isEmpty()) {
                                onSearchError(ERROR_NO_RESULTS)
                            } else {
                                mLastPage = true
                                mInfoAdapter.setItems(result.infoItems)
                                onSearchFinished()
                                return@runInUIThread
                            }
                        }
                        else -> {
                            onSearchFinished()
                        }
                    }

                    if (result == null) {
                        mInfoAdapter.setItems(MOD_ITEMS_EMPTY)
                        return@runInUIThread
                    } else {
                        mInfoAdapter.setItems(result.infoItems)
                        mCurrentResult = result
                    }
                }
            }.getOrElse { e ->
                TaskExecutors.runInUIThread {
                    if (myFuture.isCancelled || !isAdded || view==null) return@runInUIThread
                    mTaskInProgress = null
                    mInfoAdapter.setItems(MOD_ITEMS_EMPTY)
                    if (e is CurseForgeApi.ApiException) {
                        onCurseForgeError(CurseForgeUi.errorText(e.failure))
                        return@runInUIThread
                    }
                    Logging.e("SearchTask", Tools.printToString(e))
                    if (e is PlatformNotSupportedException) {
                        onSearchError(ERROR_PLATFORM_NOT_SUPPORTED)
                    } else {
                        onSearchError(ERROR_NO_RESULTS)
                    }
                }
            }
        }
    }

    companion object {
        private val MOD_ITEMS_EMPTY: MutableList<InfoItem> = ArrayList()

        const val ERROR_INTERNAL: Int = 0
        const val ERROR_NO_RESULTS: Int = 1
        const val ERROR_PLATFORM_NOT_SUPPORTED: Int = 2
    }
}