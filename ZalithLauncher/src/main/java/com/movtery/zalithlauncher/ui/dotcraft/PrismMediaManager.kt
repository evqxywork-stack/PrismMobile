package com.movtery.zalithlauncher.ui.dotcraft

import android.app.Dialog
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import android.widget.MediaController
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.media.PrismMediaLibrary
import com.movtery.zalithlauncher.feature.media.PrismMediaLibrary.Entry
import com.movtery.zalithlauncher.feature.media.PrismMediaLibrary.Kind
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Instance screenshots and actual published gameplay recordings, with explicit user actions. */
class PrismMediaManager:DialogFragment(){
    companion object{
        const val TAG="PrismMediaManager"
        @JvmStatic fun show(owner:Fragment,gameDir:File?,recordings:Boolean=false){
            val fm=owner.parentFragmentManager
            if(fm.findFragmentByTag(TAG)!=null)return
            PrismMediaManager().apply{arguments=Bundle().apply{
                putString("gameDir",gameDir?.absolutePath);putBoolean("recordings",recordings||gameDir==null)
            }}.show(fm,TAG)
        }
        /** Open the same real media manager with the selected screenshot preselected/previewed. */
        fun showSelected(owner:Fragment,gameDir:File,entry:Entry){
            if(entry.kind!=Kind.SCREENSHOT)return
            val fm=owner.parentFragmentManager
            if(fm.findFragmentByTag(TAG)!=null)return
            PrismMediaManager().apply{arguments=Bundle().apply{
                putString("gameDir",gameDir.absolutePath);putBoolean("recordings",false)
                putString("selectedScreenshot",entry.name)
            }}.show(fm,TAG)
        }

    }
    private lateinit var ui:DesktopUi
    private var modernWindow:PrismWindow?=null
    private lateinit var list:RecyclerView
    private lateinit var empty:TextView
    private lateinit var status:TextView
    private lateinit var tabs:LinearLayout
    private lateinit var preview:Button
    private lateinit var open:Button
    private lateinit var export:Button
    private lateinit var share:Button
    private lateinit var delete:Button
    private lateinit var refresh:Button
    private lateinit var more:Button
    private var thumbs:Map<Entry,Bitmap> = emptyMap()
    private var kind=Kind.SCREENSHOT
    private var gameDir:File?=null
    private var entries:List<Entry> = emptyList()
    private var selected:Entry?=null
    private var initialScreenshot:String?=null
    private var pendingExport:Entry?=null
    private var busy=false
    private var generation=0
    private var activeVideo:VideoView?=null
    private var videoControls:MediaController?=null
    private var videoDialog:AlertDialog?=null
    private val adapter=MediaAdapter()
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val document=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        val entry=pendingExport;pendingExport=null
        val uri=result.data?.data
        if(result.resultCode==android.app.Activity.RESULT_OK&&uri!=null&&entry!=null){
            val app=requireContext().applicationContext
            work(tr("Exporting…","Экспорт…"),{PrismMediaLibrary.export(app,entry,uri)}){toast(tr("Export completed","Экспорт завершён"))}
        }
    }
    override fun onCreateDialog(state:Bundle?):Dialog{
        ui=DesktopUi(requireContext())
        gameDir=arguments?.getString("gameDir")?.let(::File)
        initialScreenshot=if(state==null)arguments?.getString("selectedScreenshot") else null
        kind=if(state?.getBoolean("recordings")?:arguments?.getBoolean("recordings",false)?:false)Kind.RECORDING else Kind.SCREENSHOT
        val window=PrismWindow(requireContext(),tr("Media manager — Prism Mobile","Медиафайлы — Prism Mobile"),ui.modern,false){if(!busy)dismiss()}
        window.heading(tr("Screenshots & game recordings","Скриншоты и записи игры"),R.drawable.dc_prism_screenshots)
        modernWindow=window.takeIf{ui.modern}
        val body=ui.col()
        tabs=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
        if(!ui.modern)body.addView(tabs,LinearLayout.LayoutParams(-1,ui.dp(39)))
        val controls=object:LinearLayout(requireContext()){
            private var compact=false
            init{orientation=HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            override fun onMeasure(wSpec:Int,hSpec:Int){
                val next=MeasureSpec.getSize(wSpec)<ui.dp(if(ui.modern)680 else 570)
                if(next!=compact){
                    compact=next
                    listOf(open,export,share,delete).forEach{it.visibility=if(compact)GONE else VISIBLE}
                    more.visibility=if(compact)VISIBLE else GONE
                    listOf(preview,refresh,more).forEach{button->button.layoutParams=LinearLayout.LayoutParams(if(compact)0 else -2,ui.dp(if(ui.modern)48 else 38),if(compact)1f else 0f).apply{marginEnd=ui.dp(4)}}
                }
                super.onMeasure(wSpec,hSpec)
            }
        }
        fun action(label:String,primary:Boolean=false,call:()->Unit):Button=ui.button(label,primary,call).also{controls.addView(it,LinearLayout.LayoutParams(-2,ui.dp(if(ui.modern)48 else 38)).apply{marginEnd=ui.dp(4)})}
        preview=action(tr("Preview","Просмотр"),true){selected?.let(::previewEntry)}
        open=action(tr("Open","Открыть")){selected?.let{launch(it,false)}}
        export=action(tr("Export","Экспорт")){selected?.let(::exportEntry)}
        share=action(tr("Share","Поделиться")){selected?.let{launch(it,true)}}
        delete=action(tr("Delete","Удалить")){selected?.let(::confirmDelete)}
        refresh=action(tr("Refresh","Обновить")){load()}
        more=action(tr("More ▾","Ещё ▾")){}.apply{visibility=View.GONE}
        more.setOnClickListener {
            val active=selected!=null&&!busy
            PrismMenu.show(more,tr("Media actions","Действия с медиафайлами"),listOf(
                PrismMenu.Item(tr("Open","Открыть"),R.drawable.dc_prism_viewfolder,enabled=active){selected?.let{launch(it,false)}},
                PrismMenu.Item(tr("Export","Экспорт"),R.drawable.dc_prism_export,enabled=active){selected?.let(::exportEntry)},
                PrismMenu.Item(tr("Share","Поделиться"),R.drawable.dc_prism_copy,enabled=active){selected?.let{launch(it,true)}},
                PrismMenu.Item(tr("Delete","Удалить"),R.drawable.dc_prism_delete,enabled=active){selected?.let(::confirmDelete)}
            ))
        }
        body.addView(controls,LinearLayout.LayoutParams(-1,ui.dp(if(ui.modern)56 else 42)))
        val table=FrameLayout(requireContext()).apply{background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,14)else ui.box(DesktopUi.TABLE,DesktopUi.EDGE)}
        list=object:RecyclerView(requireContext()){
            override fun onMeasure(wSpec:Int,hSpec:Int){
                if(ui.modern){
                    val wanted=when{MeasureSpec.getSize(wSpec)>=ui.dp(650)->3;MeasureSpec.getSize(wSpec)>=ui.dp(270)->2;else->1}
                    (layoutManager as? GridLayoutManager)?.let{if(it.spanCount!=wanted)it.spanCount=wanted}
                }
                super.onMeasure(wSpec,hSpec)
            }
        }.apply{
            layoutManager=if(ui.modern)GridLayoutManager(context,2)else LinearLayoutManager(context)
            adapter=this@PrismMediaManager.adapter;itemAnimator=null;isVerticalScrollBarEnabled=true
            if(ui.modern){clipToPadding=false;setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
        }
        table.addView(list,FrameLayout.LayoutParams(-1,-1))
        empty=ui.emptyState("").apply{gravity=Gravity.CENTER}
        table.addView(empty,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        val header=ui.text(tr("Name / size / date","Название / размер / дата"),12,DesktopUi.MUTED,true).apply{setPadding(ui.dp(9),0,ui.dp(9),0);setBackgroundColor(DesktopUi.HEADER)}
        if(!ui.modern)body.addView(header,LinearLayout.LayoutParams(-1,ui.dp(30)))
        body.addView(table,LinearLayout.LayoutParams(-1,0,1f))
        window.useView(body)
        status=ui.text("",12,DesktopUi.MUTED).apply{maxLines=2}
        window.footer.addView(status,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=ui.dp(5)})
        window.footer.addView(ui.button(tr("Close","Закрыть")){if(!busy)dismiss()},LinearLayout.LayoutParams(-2,ui.dp(if(ui.modern)48 else 38)))
        redrawTabs();updateActions()
        val dialog=Dialog(requireContext(),R.style.CustomDialogStyle)
        dialog.setContentView(window)
        load()
        return dialog
    }
    override fun onStart(){
        super.onStart()
        val m=resources.displayMetrics
        dialog?.window?.setLayout(minOf(ui.dp(980),m.widthPixels-ui.dp(12)).coerceAtLeast(1),minOf(ui.dp(760),m.heightPixels-ui.dp(12)).coerceAtLeast(1))
    }
    override fun onSaveInstanceState(outState:Bundle){
        outState.putBoolean("recordings",kind==Kind.RECORDING);super.onSaveInstanceState(outState)
    }
    override fun onPause(){closeVideo();super.onPause()}
    override fun onDestroyView(){generation++;closeVideo();thumbs=emptyMap();modernWindow=null;super.onDestroyView()}
    private fun closeVideo(){
        videoControls?.hide();videoControls=null
        activeVideo?.stopPlayback();activeVideo=null
        val player=videoDialog;videoDialog=null
        if(player?.isShowing==true)player.dismiss()
    }
    private fun redrawTabs(){
        tabs.removeAllViews()
        val modern=modernWindow
        if(modern!=null){
            modern.navigation.removeAllViews()
            fun page(k:Kind,label:String,icon:Int){
                modern.nav(label,icon,kind==k,k==Kind.RECORDING||gameDir!=null){if(!busy&&kind!=k){kind=k;selected=null;redrawTabs();load()}}
            }
            page(Kind.SCREENSHOT,tr("Screenshots","Скриншоты"),R.drawable.dc_prism_screenshots)
            page(Kind.RECORDING,tr("Recordings","Видеозаписи"),R.drawable.dc_prism_export)
            modern.heading(if(kind==Kind.SCREENSHOT)tr("Instance screenshots","Скриншоты сборки")else tr("Shared recordings","Общие видеозаписи"),
                if(kind==Kind.SCREENSHOT)R.drawable.dc_prism_screenshots else R.drawable.dc_prism_export)
            return
        }
        fun tab(k:Kind,label:String){
            tabs.addView(ui.tab(label,kind==k){if(!busy&&kind!=k){kind=k;selected=null;redrawTabs();load()}}.apply{isEnabled=k==Kind.RECORDING||gameDir!=null},
                LinearLayout.LayoutParams(0,ui.dp(36),1f))
        }
        tab(Kind.SCREENSHOT,tr("Instance screenshots","Скриншоты сборки"))
        tab(Kind.RECORDING,tr("Shared recordings","Общие видеозаписи"))
    }
    private fun updateActions(){
        val enabled=selected!=null&&!busy
        listOf(preview,open,export,share,delete).forEach{it.isEnabled=enabled;it.alpha=if(enabled)1f else .45f}
        refresh.isEnabled=!busy
        more.isEnabled=enabled;more.alpha=if(enabled)1f else .45f
        isCancelable=!busy
    }
    private fun load(){
        if(busy)return
        selected=null;entries=emptyList();thumbs=emptyMap();adapter.notifyDataSetChanged()
        val currentKind=kind;val app=requireContext().applicationContext
        val targetGame=gameDir
        empty.text=tr("Loading media…","Загрузка медиафайлов…");empty.visibility=View.VISIBLE
        work(tr("Loading…","Загрузка…"),{
            val listing=if(currentKind==Kind.SCREENSHOT)PrismMediaLibrary.screenshots(targetGame) else PrismMediaLibrary.recordings(app)
            val previews=if(currentKind==Kind.SCREENSHOT)listing.entries.take(24).mapNotNull{entry->PrismMediaLibrary.thumbnail(app,entry)?.let{entry to it}}.toMap()else emptyMap()
            Pair(listing,previews)
        }){pair->
            val result=pair.first
            thumbs=pair.second
            entries=result.entries
            adapter.notifyDataSetChanged()
            empty.visibility=if(entries.isEmpty())View.VISIBLE else View.GONE
            empty.text=when{
                result.unavailable->tr("Media storage unavailable. Check access and refresh.","Хранилище недоступно. Проверьте доступ и обновите.")
                kind==Kind.SCREENSHOT->tr("No screenshots for this instance","В этой сборке пока нет скриншотов")
                else->tr("No visible launcher recordings in Movies/DotCraft","Нет доступных видеозаписей лаунчера в Movies/DotCraft")
            }
            showCount()
            initialScreenshot?.let{wanted->
                initialScreenshot=null
                val found=entries.indexOfFirst{it.kind==Kind.SCREENSHOT && it.name==wanted}
                if(found>=0){
                    selected=entries[found]
                    adapter.notifyDataSetChanged()
                    list.scrollToPosition(found)
                    updateActions()
                    selected?.let(::previewEntry)
                }else toast(tr("The selected screenshot is no longer available","Выбранный скриншот больше недоступен"))
            }
        }
    }
    private fun showCount(){
        status.text=if(kind==Kind.RECORDING) tr("Recordings • ${entries.size} • shared, not tied to an instance","Записи • ${entries.size} • общие для всех сборок")
        else tr("Screenshots • ${entries.size}","Скриншоты • ${entries.size}")
    }
    private fun <T> work(message:String,action:()->T,success:(T)->Unit){
        if(busy)return
        busy=true;status.text=message;updateActions()
        val token=++generation
        Thread{
            val result=runCatching(action)
            Handler(Looper.getMainLooper()).post{
                if(!isAdded||generation!=token)return@post
                busy=false;updateActions()
                result.onSuccess(success).onFailure{
                    toast(tr("Could not complete the media operation. Refresh and retry.","Не удалось выполнить операцию. Обновите список и повторите."))
                    showCount()
                }
            }
        }.apply{name="Prism media";start()}
    }
    private fun toast(text:String)=Toast.makeText(requireContext(),text,Toast.LENGTH_SHORT).show()
    private fun previewEntry(entry:Entry){
        if(entry.kind==Kind.RECORDING){previewVideo(entry);return}
        val app=requireContext().applicationContext
        work(tr("Loading preview…","Загрузка изображения…"),{
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            PrismMediaLibrary.open(app,entry).use{BitmapFactory.decodeStream(it,null,bounds)}
            var sample=1
            while(bounds.outWidth/sample>1600||bounds.outHeight/sample>1600)sample*=2
            val bitmap=PrismMediaLibrary.open(app,entry).use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}
            bitmap?:throw java.io.IOException("Invalid image")
        }){bitmap:Bitmap->
            showCount()
            val image=ImageView(requireContext()).apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER;adjustViewBounds=true}
            val content=FrameLayout(requireContext()).apply{addView(image,FrameLayout.LayoutParams(-1,minOf(ui.dp(440),resources.displayMetrics.heightPixels/2)))}
            PrismAlertDialog.Builder(requireContext()).setTitle(entry.name).setView(content).setPositiveButton(android.R.string.ok,null).show()
        }
    }
    private fun previewVideo(entry:Entry){
        val app=requireContext().applicationContext
        work(tr("Preparing video…","Подготовка видео…"),{PrismMediaLibrary.shareUri(app,entry)}){uri->
            showCount()
            closeVideo()
            val player=VideoView(requireContext()).apply{
                contentDescription=entry.name;tag=uri
            }
            val controller=MediaController(requireContext()).apply{setAnchorView(player)}
            val content=ui.col()
            val hint=ui.text(tr("Loading video…","Загрузка видео…"),12,DesktopUi.MUTED)
            val playerFrame=FrameLayout(requireContext()).apply{setBackgroundColor(android.graphics.Color.BLACK)}
            playerFrame.addView(player,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
            content.addView(playerFrame,LinearLayout.LayoutParams(-1,minOf(ui.dp(360),resources.displayMetrics.heightPixels/2)))
            content.addView(hint,LinearLayout.LayoutParams(-1,-2))
            val dlg=PrismAlertDialog.Builder(requireContext()).setTitle(entry.name).setView(content)
                .setNegativeButton(tr("Open externally","Открыть в плеере")){_,_->launch(entry,false)}
                .setPositiveButton(tr("Close","Закрыть"),null).create()
            activeVideo=player;videoControls=controller;videoDialog=dlg
            player.setMediaController(controller)
            player.setOnPreparedListener{if(activeVideo===player){hint.text=tr("Tap the video for playback controls","Нажмите на видео для управления");player.start()}}
            player.setOnErrorListener{_,_,_->
                if(activeVideo===player)hint.text=tr("Video cannot be decoded here. Use Open externally.","Не удалось воспроизвести видео. Откройте его во внешнем плеере.")
                true
            }
            dlg.setOnDismissListener{
                if(activeVideo===player){controller.hide();player.stopPlayback();activeVideo=null;videoControls=null;videoDialog=null}
            }
            dlg.show()
            runCatching{player.setVideoURI(uri)}.onFailure{
                hint.text=tr("Video cannot be opened here. Use Open externally.","Не удалось открыть видео. Используйте внешний плеер.")
            }
        }
    }
    private fun launch(entry:Entry,send:Boolean){
        val app=requireContext().applicationContext
        work(tr("Preparing media…","Подготовка медиафайла…"),{PrismMediaLibrary.shareUri(app,entry)}){uri->
            showCount()
            val intent=Intent(if(send)Intent.ACTION_SEND else Intent.ACTION_VIEW).apply{
                if(send){type=entry.mime;putExtra(Intent.EXTRA_STREAM,uri)}else setDataAndType(uri,entry.mime)
                clipData=ClipData.newRawUri(entry.name,uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching{startActivity(Intent.createChooser(intent,entry.name))}.onFailure{toast(tr("No compatible app found","Нет подходящего приложения"))}
        }
    }
    private fun exportEntry(entry:Entry){
        pendingExport=entry
        val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type=entry.mime;putExtra(Intent.EXTRA_TITLE,entry.name)
        }
        runCatching{document.launch(intent)}.onFailure{pendingExport=null;toast(tr("Document picker unavailable","Выбор места сохранения недоступен"))}
    }
    private fun confirmDelete(entry:Entry){
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Delete media?","Удалить медиафайл?"))
            .setMessage(entry.name+"\n"+tr("This permanently deletes the selected file.","Выбранный файл будет удалён безвозвратно."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Delete","Удалить")){_,_->
                val app=requireContext().applicationContext
                work(tr("Deleting…","Удаление…"),{PrismMediaLibrary.delete(app,entry)}){selected=null;load()}
            }.show()
    }
    private inner class MediaAdapter:RecyclerView.Adapter<MediaHolder>(){
        override fun onCreateViewHolder(parent:ViewGroup,viewType:Int)=MediaHolder(ui.row())
        override fun getItemCount()=entries.size
        override fun onBindViewHolder(holder:MediaHolder,position:Int)=holder.bind(entries[position],position)
    }
    private inner class MediaHolder(private val row:LinearLayout):RecyclerView.ViewHolder(row){
        private val icon=ImageView(row.context)
        private val name=ui.text("",14,DesktopUi.TEXT,true)
        private val info=ui.text("",12,DesktopUi.MUTED)
        init{
            row.gravity=Gravity.CENTER_VERTICAL;row.setPadding(ui.dp(8),ui.dp(5),ui.dp(8),ui.dp(5))
            row.layoutParams=RecyclerView.LayoutParams(-1,-2);row.minimumHeight=ui.dp(53)
            val labels=ui.col();labels.addView(name);labels.addView(info)
            name.maxLines=2;name.ellipsize=TextUtils.TruncateAt.MIDDLE;info.maxLines=2
            if(ui.modern){
                row.orientation=LinearLayout.VERTICAL;row.gravity=Gravity.TOP
                row.setPadding(ui.dp(8),ui.dp(8),ui.dp(8),ui.dp(8))
                (row.layoutParams as RecyclerView.LayoutParams).setMargins(ui.dp(4),ui.dp(4),ui.dp(4),ui.dp(4))
                val thumbnail=FrameLayout(row.context).apply{background=ui.modernBox(DesktopUi.MODERN_BG,10);clipToOutline=true}
                thumbnail.addView(icon,FrameLayout.LayoutParams(-1,-1))
                row.addView(thumbnail,LinearLayout.LayoutParams(-1,ui.dp(106)))
                row.addView(labels,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(7)})
                info.setPadding(0,ui.dp(4),0,0)
            }else{
                row.addView(icon,LinearLayout.LayoutParams(ui.dp(52),ui.dp(38)).apply{marginEnd=ui.dp(9)})
                row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
            }
            row.isFocusable=true
        }
        fun bind(entry:Entry,index:Int){
            val thumbnail=thumbs[entry]
            if(thumbnail!=null){icon.setImageBitmap(thumbnail);icon.scaleType=ImageView.ScaleType.CENTER_CROP}
            else {icon.setImageResource(if(entry.kind==Kind.SCREENSHOT)R.drawable.dc_prism_screenshots else R.drawable.dc_prism_export);icon.scaleType=ImageView.ScaleType.FIT_CENTER}
            name.text=entry.name
            info.text=Formatter.formatShortFileSize(row.context,entry.size)+"  ·  "+SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(Date(entry.modified))
            val chosen=selected==entry;row.isSelected=chosen
            val color=if(chosen)DesktopUi.SELECT else if(index%2==0)DesktopUi.TABLE else DesktopUi.ALT
            row.background=if(ui.modern){
                val fill=if(chosen)DesktopUi.MODERN_SELECTED else DesktopUi.MODERN_ELEVATED
                android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x20FFFFFF),
                    ui.modernBox(fill,12,if(chosen)DesktopUi.BLUE else fill),null)
            }else ui.clickBox(color,if(chosen)DesktopUi.BLUE else color)
            row.contentDescription=entry.name+", "+info.text
            row.setOnClickListener{if(!busy){selected=entry;adapter.notifyDataSetChanged();updateActions()}}
        }
    }
}
