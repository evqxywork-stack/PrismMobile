package com.movtery.zalithlauncher.ui.subassembly.modlist

import android.content.Context
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.LayoutAnimationController
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Button
import android.widget.TextView
import com.movtery.zalithlauncher.feature.download.VersionAdapter
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.dotcraft.PrismSkin
import com.movtery.zalithlauncher.utils.ZHTools
import androidx.annotation.CallSuper
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.movtery.anim.AnimPlayer
import com.movtery.anim.animations.Animations
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.databinding.FragmentModDownloadBinding
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.fragment.FragmentWithAnim
import com.movtery.zalithlauncher.utils.anim.AnimUtils
import com.movtery.zalithlauncher.utils.anim.AnimUtils.Companion.playVisibilityAnim
import com.movtery.zalithlauncher.utils.stringutils.StringUtils
import java.util.concurrent.Future


abstract class ModListFragment : FragmentWithAnim(R.layout.fragment_mod_download) {
    private lateinit var binding: FragmentModDownloadBinding
    protected lateinit var recyclerView: RecyclerView
    protected lateinit var releaseCheckBox: CheckBox
    protected var fragmentActivity: FragmentActivity? = null
    private var parentAdapter: RecyclerView.Adapter<*>? = null
    protected var currentTask: Future<*>? = null
    private var releaseCheckBoxVisible = true
    private val parentElementAnimPlayer = AnimPlayer()
    private var isInitialized: Boolean = false
    protected open val prismDownloadPicker = false
    private var downloadWindow: PrismWindow? = null
    private var pickerAction: Button? = null
    private var pickerLink: Button? = null
    private var pickerBack: Button? = null
    private var pickerStatus: TextView? = null
    private var groupAdapter: RecyclerView.Adapter<*>? = null
    private var groupTitle: String? = null
    private var pickerBusy = false
    private fun tr(en:String,ru:String)=DesktopUi(requireContext()).tr(en,ru)


    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentModDownloadBinding.inflate(layoutInflater)
        recyclerView = binding.recyclerView
        releaseCheckBox = binding.releaseVersion
        if (!prismDownloadPicker) return binding.root
        val ui=DesktopUi(requireContext())
        // Keep the genuine resource detail widgets and their listeners, but use the
        // same native desktop window and explicit actions as other Prism screens.
        binding.root.setBackgroundColor(DesktopUi.WINDOW)
        binding.operateLayout.background=ui.box(DesktopUi.PANEL,DesktopUi.EDGE)
        binding.modsLayout.getChildAt(0).setBackgroundColor(DesktopUi.HEADER)
        binding.modsLayout.getChildAt(1).background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE)
        PrismSkin.apply(binding.root)
        binding.root.applyModern()
        val window=PrismWindow(requireContext(),tr("Select download — Prism Mobile","Выбор загрузки — Prism Mobile"),false,false){forceBack()}
        downloadWindow=window
        window.heading(tr("Minecraft versions","Версии Minecraft"),R.drawable.dc_prism_minecraft)
        window.useView(binding.root)
        binding.returnButton.visibility=View.GONE
        // Local refresh/release controls keep their real listeners; footer stays available even on narrow devices.
        val controls=window.footer
        pickerBack=ui.button(tr("Back","Назад")){if(onBackPressed())forceBack()}.also{
            controls.addView(it,LinearLayout.LayoutParams(-2,ui.dp(38)))
        }
        pickerStatus=ui.text("",12,DesktopUi.MUTED).apply{maxLines=2}
        controls.addView(pickerStatus,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=ui.dp(8);marginEnd=ui.dp(6)})
        pickerLink=ui.button(tr("Link","Ссылка")){
            (recyclerView.adapter as? VersionAdapter)?.selectedItem()?.fileUrl?.takeIf{it.isNotBlank()}?.let{ZHTools.openLink(requireContext(),it)}
        }.also{controls.addView(it,LinearLayout.LayoutParams(-2,ui.dp(38)).apply{marginEnd=ui.dp(5)})}
        pickerAction=ui.button(tr("Select files","Выбрать файл"),true){
            val current=recyclerView.adapter
            if(current is VersionAdapter)current.installSelected(requireContext())
            else if(groupAdapter!=null)switchToChild(groupAdapter,groupTitle)
        }.also{controls.addView(it,LinearLayout.LayoutParams(-2,ui.dp(38)))}
        updatePicker()
        return window
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.apply {
            recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView1: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView1, dx, dy)
                    val layoutManager = recyclerView1.layoutManager as LinearLayoutManager?
                    if (layoutManager != null && recyclerView1.adapter != null) {
                        val lastPosition = layoutManager.findFirstVisibleItemPosition()
                        val b = lastPosition >= 12

                        AnimUtils.setVisibilityAnim(binding.backToTop, b)
                    }
                }
            })
            recyclerView.layoutAnimation = if(prismDownloadPicker) null else LayoutAnimationController(AnimationUtils.loadAnimation(requireContext(), R.anim.fade_downwards))
            if(prismDownloadPicker)recyclerView.itemAnimator=null
            recyclerView.layoutManager = LinearLayoutManager(requireContext())

            refreshButton.setOnClickListener { refreshTask() }
            releaseVersion.setOnClickListener { currentTask = initRefresh() }
            returnButton.setOnClickListener { ZHTools.onBackPressed(requireActivity()) }

            backToTop.setOnClickListener { recyclerView.smoothScrollToPosition(0) }
        }

        if (!isInitialized) {
            isInitialized = true
            init()
        }
        refreshCreatedView()
    }

    @CallSuper
    protected open fun init() {
        currentTask = initRefresh()
    }

    protected open fun refreshCreatedView() {}

    override fun onAttach(context: Context) {
        super.onAttach(context)
        this.fragmentActivity = requireActivity()
    }

    override fun onPause() {
        cancelTask()
        super.onPause()
    }

    override fun onDestroy() {
        cancelTask()
        super.onDestroy()
    }

    override fun onBackPressed(): Boolean {
        return parentAdapter?.let { adapter ->
            hideParentElement(false)
            recyclerView.adapter = adapter
            if(!prismDownloadPicker)recyclerView.scheduleLayoutAnimation()
            parentAdapter = null
            updatePicker()
            false
        } ?: true
    }

    private fun hideParentElement(hide: Boolean) {
        cancelTask()
        if(prismDownloadPicker){
            binding.refreshButton.visibility=if(hide)View.GONE else View.VISIBLE
            binding.releaseVersion.visibility=if(hide || !releaseCheckBoxVisible)View.GONE else View.VISIBLE
            binding.selectTitle.visibility=if(hide)View.VISIBLE else View.GONE
            return
        }

        binding.apply {
            refreshButton.isEnabled = !hide
            releaseVersion.isEnabled = !hide

            parentElementAnimPlayer.clearEntries()
            parentElementAnimPlayer
                .duration((AllSettings.animationSpeed.getValue() * 0.7).toLong())
                .apply(AnimPlayer.Entry(selectTitle, if (hide) Animations.FadeIn else Animations.FadeOut))
                .apply(AnimPlayer.Entry(refreshButton, if (hide) Animations.FadeOut else Animations.FadeIn))

            if (releaseCheckBoxVisible)
                parentElementAnimPlayer.apply(AnimPlayer.Entry(releaseVersion, if (hide) Animations.FadeOut else Animations.FadeIn))

            parentElementAnimPlayer.setOnStart {
                selectTitle.visibility = View.VISIBLE
                refreshButton.visibility = View.VISIBLE
                if (releaseCheckBoxVisible) releaseVersion.visibility = View.VISIBLE
            }

            parentElementAnimPlayer.setOnEnd {
                if (!hide) selectTitle.visibility = View.GONE
                else {
                    refreshButton.visibility = View.GONE
                    if (releaseCheckBoxVisible) releaseVersion.visibility = View.GONE
                }
            }

            parentElementAnimPlayer.start()
        }
    }

    private fun cancelTask() {
        currentTask?.apply { if (!isDone) cancel(true) }
    }

    private fun refreshTask() {
        currentTask = refresh()
    }

    protected abstract fun initRefresh(): Future<*>?
    protected abstract fun refresh(): Future<*>?

    protected fun componentProcessing(state: Boolean) {
        if(prismDownloadPicker){
            pickerBusy=state
            if(state){groupAdapter=null;groupTitle=null}
            updatePicker()
        }
        binding.apply {
            playVisibilityAnim(loadingLayout, state)
            recyclerView.visibility = if (state) View.GONE else View.VISIBLE
            refreshButton.isEnabled = !state
            releaseVersion.isEnabled = !state
        }
    }

    /**
     * 如果一个Map中没有包含指定Key的List集合，则创建一个新的ArrayList，并将元素添加进去
     * 如果这个Map中存在这个集合，则直接将元素添加进去
     */
    protected fun <K, E> addIfAbsent(map: MutableMap<K, MutableList<E>>, key: K, element: E) {
        map.computeIfAbsent(key) { ArrayList() }
            .add(element)
    }

    protected fun setTitleText(nameText: String?) {
        binding.title.text = nameText
    }

    protected fun setDescription(text: String) {
        binding.description.apply {
            this.visibility = View.VISIBLE
            this.text = text
        }
    }

    protected fun setIcon(icon: Drawable?) {
        binding.icon.setImageDrawable(icon)
    }

    protected fun getIconView() = binding.icon

    protected fun setReleaseCheckBoxGone() {
        releaseCheckBoxVisible = false
        binding.releaseVersion.visibility = View.GONE
    }

    protected fun setFailedToLoad(reasons: String?) {
        val text = fragmentActivity!!.getString(R.string.mod_failed_to_load_list)
        binding.failedToLoad.text = if (reasons == null) text else StringUtils.insertNewline(text, reasons)
        playVisibilityAnim(binding.failedToLoad, true)
    }

    protected fun cancelFailedToLoad() {
        playVisibilityAnim(binding.failedToLoad, false)
    }

    protected fun setLink(link: String?) {
        link?.let { uri ->
            binding.launchLink.apply {
                this.setOnClickListener { ZHTools.openLink(fragmentActivity, uri) }
                AnimUtils.setVisibilityAnim(this, true)
            }
        }
    }

    protected fun setMCMod(link: String?) {
        if (ZHTools.areaChecks("zh")) {
            link?.let { uri ->
                binding.mcmodLink.apply {
                    this.visibility = View.VISIBLE
                    this.paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                    this.setOnClickListener { ZHTools.openLink(fragmentActivity, uri) }
                }
            }
        }
    }

    protected fun addMoreView(view: View) {
        binding.moreLayout.addView(view)
    }

    protected fun removeMoreView(view: View) {
        binding.moreLayout.removeView(view)
    }

    fun selectDownloadGroup(adapter:RecyclerView.Adapter<*>,title:String){
        if(!prismDownloadPicker){switchToChild(adapter,title);return}
        groupAdapter=adapter;groupTitle=title;updatePicker()
    }
    private fun updatePicker(){
        val button=pickerAction?:return
        val files=recyclerView.adapter as? VersionAdapter
        val selected=files?.selectedItem()
        downloadWindow?.heading(if(files==null)tr("Minecraft versions","Версии Minecraft") else tr("Choose a file","Выбор файла"),
            if(files==null)R.drawable.dc_prism_minecraft else R.drawable.dc_prism_export)
        button.text=if(files==null)tr("Select files","Выбрать файл") else tr("Download","Скачать")
        button.isEnabled=!pickerBusy && (if(files==null)groupAdapter!=null else selected!=null)
        button.alpha=if(button.isEnabled)1f else .45f
        pickerLink?.visibility=if(files!=null && selected?.fileUrl?.isNotBlank()==true)View.VISIBLE else View.GONE
        pickerStatus?.text=when{
            pickerBusy->tr("Loading…","Загрузка…")
            selected!=null->selected.fileName
            files!=null->tr("Select a file","Выберите файл")
            groupTitle!=null->groupTitle
            else->tr("Select Minecraft and loader","Выберите Minecraft и загрузчик")
        }
        (binding.modsLayout.getChildAt(0) as? TextView)?.text=if(files!=null)tr("File name / version / date","Файл / версия / дата") else tr("Minecraft / loader / files","Minecraft / загрузчик / файлы")
    }
    fun switchToChild(adapter: RecyclerView.Adapter<*>?, title: String?) {
        if ((prismDownloadPicker || currentTask?.isDone==true) && adapter != null) {
            binding.apply {
                //保存父级，设置选中的标题文本，切换至子级
                parentAdapter = recyclerView.adapter
                selectTitle.text = title
                hideParentElement(true)
                recyclerView.adapter = adapter
                if(prismDownloadPicker){
                    (adapter as? VersionAdapter)?.onSelection={updatePicker()}
                    recyclerView.scrollToPosition(0)
                    updatePicker()
                }else recyclerView.scheduleLayoutAnimation()
            }
        }
    }

    override fun slideIn(animPlayer: AnimPlayer) {
        if(prismDownloadPicker)return
        binding.apply {
            animPlayer.apply(AnimPlayer.Entry(modsLayout, Animations.BounceInDown))
                .apply(AnimPlayer.Entry(operateLayout, Animations.BounceInLeft))
                .apply(AnimPlayer.Entry(icon, Animations.Wobble))
                .apply(AnimPlayer.Entry(title, Animations.FadeInLeft))
                .apply(AnimPlayer.Entry(description, Animations.FadeInLeft))
        }
    }

    override fun slideOut(animPlayer: AnimPlayer) {
        if(prismDownloadPicker)return
        animPlayer.apply(AnimPlayer.Entry(binding.modsLayout, Animations.FadeOutUp))
            .apply(AnimPlayer.Entry(binding.operateLayout, Animations.FadeOutRight))
    }
}
