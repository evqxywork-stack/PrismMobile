package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Color
import android.content.res.ColorStateList
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import com.movtery.zalithlauncher.ui.view.AnimButton
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.utils.ZHTools
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

object PrismGameDialogs {
    /** Compact actual warning, reused for UI verification. Values are MiB, not percentages of total RAM. */
    @JvmStatic fun memoryContent(ui:DesktopUi,available:Int,allocated:Int,addressSpace:Boolean):LinearLayout {
        val content=ui.col().apply{setPadding(ui.dp(if(ui.modern)16 else 12),ui.dp(if(ui.modern)12 else 8),ui.dp(if(ui.modern)16 else 12),ui.dp(if(ui.modern)10 else 5))}
        val warning=ui.text(ui.tr("Insufficient available memory","Недостаточно доступной памяти"),15,0xFFF0BE66.toInt(),true)
        if(ui.modern){
            val notice=ui.row().apply{
                gravity=Gravity.CENTER_VERTICAL
                setPadding(ui.dp(10),ui.dp(8),ui.dp(10),ui.dp(8))
                background=ui.modernBox(0xFF3B352C.toInt(),12)
                addView(ui.text("!",18,0xFFF0BE66.toInt(),true).apply{
                    gravity=Gravity.CENTER
                    background=ui.modernBox(0xFF514537.toInt(),8)
                },LinearLayout.LayoutParams(ui.dp(34),ui.dp(34)).apply{marginEnd=ui.dp(9)})
                addView(warning,LinearLayout.LayoutParams(0,-2,1f))
            }
            content.addView(notice,LinearLayout.LayoutParams(-1,-2))
        }else content.addView(warning)
        ui.line(content,ui.tr("The requested Minecraft memory exceeds what is currently available. Starting may cause a crash.","Запрошенный объём памяти Minecraft больше доступного. При запуске возможен вылет."))
        val values=ui.col().apply{
            background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,12)else ui.box(DesktopUi.TABLE,DesktopUi.EDGE,2)
            setPadding(ui.dp(if(ui.modern)12 else 9),ui.dp(if(ui.modern)10 else 7),ui.dp(if(ui.modern)12 else 9),ui.dp(if(ui.modern)10 else 7))
        }
        fun row(label:String,value:String,color:Int){
            val r=ui.row().apply{gravity=Gravity.CENTER_VERTICAL}
            r.addView(ui.text(label,13,DesktopUi.MUTED),LinearLayout.LayoutParams(0,-2,1f))
            r.addView(ui.text(value,13,color,true),LinearLayout.LayoutParams(-2,-2))
            values.addView(r,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(5)})
        }
        row(if(addressSpace)ui.tr("Free address space","Свободное адресное пространство")else ui.tr("Available RAM","Доступная ОЗУ"),
            "${available.coerceAtLeast(0)} MiB",DesktopUi.TEXT)
        row(ui.tr("Allocated to game","Выделено игре"),"${allocated.coerceAtLeast(0)} MiB",0xFFFF8F8F.toInt())
        if(allocated>available&&available>=0){
            val missing=(allocated.toLong()-available.toLong()).coerceAtLeast(0)
            row(ui.tr("Shortfall","Не хватает"),"$missing MiB",0xFFF0BE66.toInt())
            val comparison=android.widget.ProgressBar(ui.context,null,android.R.attr.progressBarStyleHorizontal).apply{
                max=1000
                progress=if(allocated>0)((available.toDouble()/allocated)*1000).toInt().coerceIn(0,1000)else 0
                progressTintList=android.content.res.ColorStateList.valueOf(DesktopUi.BLUE)
                progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0xFF925052.toInt())
                contentDescription=ui.tr("Available memory relative to requested","Доступная память относительно запрошенной")
            }
            values.addView(comparison,LinearLayout.LayoutParams(-1,ui.dp(if(ui.modern)8 else 6)).apply{topMargin=ui.dp(3)})
        }
        content.addView(values,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(5);bottomMargin=ui.dp(4)})
        ui.line(content,ui.tr("Cancel to reduce the allocation in the Java settings, or continue at your own risk.","Отмените запуск и уменьшите выделение в настройках Java, либо продолжите на свой риск."))
        return content
    }

    /** Worker-only gate. A dismissed/destroyed Activity is a cancelled launch, never an implicit YES. */
    @JvmStatic fun awaitMemory(activity:AppCompatActivity,available:Int,allocated:Int,addressSpace:Boolean):Boolean {
        check(Looper.myLooper()!=Looper.getMainLooper()){"Memory warning must not block the UI thread"}
        val done=CountDownLatch(1)
        val accepted=AtomicBoolean(false)
        activity.runOnUiThread {
            if(activity.isDestroyed||activity.isFinishing||activity.lifecycle.currentState==Lifecycle.State.DESTROYED){done.countDown();return@runOnUiThread}
            val ui=DesktopUi(activity)
            val dialog=PrismAlertDialog.Builder(activity)
                .setTitle(ui.tr("Memory warning","Предупреждение о памяти"))
                .setIcon(android.R.drawable.ic_dialog_alert)
                .setView(ui.scrolling(memoryContent(ui,available,allocated,addressSpace)))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(ui.tr("Continue","Продолжить")){_,_->accepted.set(true)}
                .create()
            val observer=LifecycleEventObserver{_,event->
                if(event==Lifecycle.Event.ON_DESTROY){
                    accepted.set(false);dialog.dismiss();done.countDown()
                }
            }
            dialog.setOnDismissListener{
                activity.lifecycle.removeObserver(observer)
                done.countDown()
            }
            activity.lifecycle.addObserver(observer)
            try {dialog.show()} catch(_:RuntimeException){
                activity.lifecycle.removeObserver(observer)
                accepted.set(false);done.countDown()
            }
        }
        try {done.await()}catch(_:InterruptedException){Thread.currentThread().interrupt();return false}
        return accepted.get()&&!activity.isDestroyed&&!activity.isFinishing
    }

    @JvmStatic fun confirmForceClose(activity:AppCompatActivity) {
        val ui=DesktopUi(activity)
        PrismAlertDialog.Builder(activity)
            .setTitle(R.string.option_force_close)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .setMessage(R.string.force_exit_confirm)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(ui.tr("Force close","Завершить")){_,_->ZHTools.killProcess()}
            .show()
    }

    /** Native key picker only (not the user's editable gameplay controls). Selected keys retain
     * an unmistakable highlight and existing tags/click listeners; no key mapping changes. */
    @JvmStatic fun styleKeyboard(root:View,send:View,close:View,window:Window?) {
        val ui=DesktopUi(root.context)
        if(!ui.modern)return
        root.background=ui.modernBox(DesktopUi.MODERN_BG,14)
        window?.setBackgroundDrawable(ui.modernBox(DesktopUi.MODERN_BG,14))
        fun styles(view:View) {
            if(view is AnimButton) {
                val primary=view===send
                val isKey=view.tag is Int
                view.background=if(isKey)StateListDrawable().apply {
                    addState(intArrayOf(-android.R.attr.state_enabled),ui.modernBox(DesktopUi.MODERN_BG,8))
                    addState(intArrayOf(android.R.attr.state_selected),ui.modernBox(DesktopUi.MODERN_SELECTED,8,DesktopUi.BLUE))
                    addState(intArrayOf(android.R.attr.state_pressed),ui.modernBox(DesktopUi.MODERN_SELECTED,8))
                    addState(intArrayOf(android.R.attr.state_focused),ui.modernBox(DesktopUi.MODERN_ELEVATED,8,DesktopUi.BLUE))
                    addState(intArrayOf(),ui.modernBox(DesktopUi.MODERN_ELEVATED,8))
                }else ui.commandBox(primary)
                view.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),
                    intArrayOf(DesktopUi.MUTED,if(primary)DesktopUi.MODERN_INK else DesktopUi.TEXT)))
                view.setPadding(ui.dp(if(isKey)3 else 14),ui.dp(3),ui.dp(if(isKey)3 else 14),ui.dp(3))
                if(isKey) {
                    // This is a horizontally scrollable PC-style keyboard. Keep each original
                    // weighted key position/mapping, but reveal the rounded spaces between keys.
                    val lp=view.layoutParams as? ViewGroup.MarginLayoutParams
                    if(lp!=null){lp.setMargins(ui.dp(1),ui.dp(1),ui.dp(1),ui.dp(1));view.layoutParams=lp}
                }
            }
            if(view is ViewGroup)for(i in 0 until view.childCount)styles(view.getChildAt(i))
        }
        styles(root)
        close.layoutParams=close.layoutParams.apply{width=ui.dp(48);height=ui.dp(48)}
        close.setPadding(ui.dp(14),ui.dp(14),ui.dp(14),ui.dp(14))
        close.contentDescription=ui.tr("Close","Закрыть")
        close.background=ui.commandBox()
    }

    /** Modern variants of the two game file selectors; the actual RecyclerView/selection callback
     * remains the original one. Other AbstractSelectDialog users get the common global style. */
    @JvmStatic fun stylePicker(root:View,title:TextView,close:View,recycler:View) {
        val ui=DesktopUi(root.context)
        if(!ui.modern)return
        root.setPadding(ui.dp(16),ui.dp(12),ui.dp(16),ui.dp(12))
        title.textSize=17f
        close.layoutParams=close.layoutParams.apply{width=ui.dp(48);height=ui.dp(48)}
        close.setPadding(ui.dp(13),ui.dp(13),ui.dp(13),ui.dp(13))
        close.background=ui.commandBox()
        recycler.background=ui.modernBox(DesktopUi.MODERN_BG,12)
        recycler.setPadding(ui.dp(5),ui.dp(6),ui.dp(5),ui.dp(6))
    }

    /** Only the two editor panels, not the selected control or the color swatches. */
    @JvmStatic fun styleEditorPanels(properties:View,colorPicker:View) {
        val ui=DesktopUi(properties.context)
        if(!ui.modern)return
        properties.background=ui.modernBox(DesktopUi.MODERN_SURFACE,14,DesktopUi.MODERN_ELEVATED)
        colorPicker.background=ui.modernBox(DesktopUi.MODERN_SURFACE,14,DesktopUi.MODERN_ELEVATED)
    }

    /** Game-loading notice, not part of the recorder or touch-control layer. */
    @JvmStatic fun styleLaunchNotice(view:TextView) {
        val ui=DesktopUi(view.context)
        view.background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,12)else ui.box(DesktopUi.HEADER,DesktopUi.EDGE,2)
        view.setTextColor(DesktopUi.TEXT);view.textSize=13f;view.gravity=Gravity.START or Gravity.CENTER_VERTICAL
        view.maxWidth=minOf(ui.dp(480),(view.resources.displayMetrics.widthPixels-ui.dp(30)).coerceAtLeast(ui.dp(120)))
        view.setPadding(ui.dp(if(ui.modern)14 else 10),ui.dp(if(ui.modern)10 else 8),ui.dp(if(ui.modern)14 else 10),ui.dp(if(ui.modern)10 else 8));view.includeFontPadding=false
        val icon=ui.context.getDrawable(R.drawable.dc_prism_launch)?.apply{setBounds(0,0,ui.dp(19),ui.dp(19))}
        view.setCompoundDrawablesRelative(icon,null,null,null);view.compoundDrawablePadding=ui.dp(8)
    }
}
