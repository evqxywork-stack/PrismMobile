package com.movtery.zalithlauncher.ui.dotcraft

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.widget.SwitchCompat
import androidx.recyclerview.widget.RecyclerView
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.view.AnimTextView
import net.kdt.pojavlaunch.customcontrols.ControlLayout
import net.kdt.pojavlaunch.customcontrols.keyboard.TouchCharInput
import kotlin.math.max
import kotlin.math.min

/**
 * Native widget styling bridge for Android-specific screens with no Prism desktop counterpart.
 * Alters presentation only: existing IDs, adapters, handlers, validators, progress values,
 * keyboard input, state labels and Android accessibility are retained.
 */
object PrismSkin {
    @JvmStatic fun apply(root:View){
        if(root is PrismWindow||root is PrismHomeView||root is PrismNewInstanceView)return
        val ui=DesktopUi(root.context)
        val font=runCatching{Typeface.createFromAsset(root.context.assets,"dotcraft-fonts/NotoSans-Regular.ttf")}.getOrElse{Typeface.DEFAULT}
        val textColors=ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(DesktopUi.MUTED,DesktopUi.TEXT))
        val checkedColors=ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(DesktopUi.EDGE,ui.accent,DesktopUi.EDGE))
        fun background(toggle:Boolean=false)=StateListDrawable().apply{
            addState(intArrayOf(-android.R.attr.state_enabled),ui.box(DesktopUi.TABLE,DesktopUi.EDGE))
            if(toggle)addState(intArrayOf(android.R.attr.state_checked),ui.clickBox(DesktopUi.SELECT,ui.accent))
            addState(intArrayOf(),ui.commandBox())
        }
        fun fontSize(v:TextView,limit:Float=17f,minimum:Float=0f){
            v.typeface=Typeface.create(font,v.typeface?.style?:Typeface.NORMAL)
            val sp=v.textSize/v.resources.displayMetrics.scaledDensity
            if(sp>limit||sp<minimum)v.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp.coerceIn(minimum,limit))
            v.includeFontPadding=false
            // Some inherited Light theme labels explicitly used black / dark gray, invisible on a dark Prism card.
            val c=v.currentTextColor
            val high=max(Color.red(c),max(Color.green(c),Color.blue(c)))
            val low=min(Color.red(c),min(Color.green(c),Color.blue(c)))
            if(Color.alpha(c)>0&&high-low<25&&high<100)v.setTextColor(textColors)
            else if(ui.nova&&c==DesktopUi.BLUE)v.setTextColor(ui.link)
        }
        fun action(v:TextView,toggle:Boolean=false){
            fontSize(v,14f,11f)
            v.setTextColor(textColors)
            v.setSingleLine(false)
            v.maxLines=2
            v.gravity=Gravity.CENTER
            v.minimumHeight=ui.dp(if(ui.modern)44 else if(ui.compact)32 else 40)
            v.setPadding(ui.dp(7),ui.dp(4),ui.dp(7),ui.dp(4))
            v.backgroundTintList=null
            v.background=if(ui.nova&&!toggle)ui.commandBox()else background(toggle)
        }
        fun style(v:View){
            if(v is android.webkit.WebView)return
            // User-configurable gameplay buttons and the tiny hidden IME bridge are not menu widgets.
            if(v is ControlLayout||v is TouchCharInput||v is PrismWindow||v is PrismHomeView||v is PrismNewInstanceView)return
            // Native DesktopUi controls already have a semantic primary/selected state.
            if(ui.modern && (v.getTag(R.id.prism_native_widget)==true || v is PrismResourceBrowserLayout || v is PrismResourcePreview || v is PrismResourceRow || v is PrismDownloadRow))return
            if(ui.modern && v is ViewGroup && v.background is android.graphics.drawable.ColorDrawable) {
                val color=(v.background as android.graphics.drawable.ColorDrawable).color
                when(color) {
                    DesktopUi.TABLE,DesktopUi.BG,DesktopUi.SETTINGS -> v.setBackgroundColor(ui.canvas)
                    DesktopUi.PANEL,DesktopUi.HEADER -> v.setBackgroundColor(ui.surface)
                    DesktopUi.SELECT,0xFF1F485E.toInt() -> v.background=ui.modernBox(DesktopUi.MODERN_SELECTED,if(ui.nova)14 else 5)
                    0xFF1B1E20.toInt() -> if(ui.nova)v.setBackgroundColor(ui.canvas)
                    0xFF2A2E32.toInt() -> if(ui.nova)v.setBackgroundColor(ui.surface)
                }
            }
            when(v){
                is CheckBox -> {fontSize(v,14f);v.buttonDrawable=v.context.getDrawable(R.drawable.dc_qt_check);v.buttonTintList=null;v.setTextColor(textColors);v.isAllCaps=false;v.minimumHeight=ui.dp(32)}
                is RadioButton -> {fontSize(v,14f);v.buttonTintList=checkedColors;v.setTextColor(textColors);v.isAllCaps=false;v.minimumHeight=ui.dp(32)}
                is SwitchCompat -> {fontSize(v,14f);v.thumbTintList=checkedColors;v.trackTintList=ColorStateList.valueOf(if(ui.nova)ui.edge else DesktopUi.HEADER);v.setTextColor(textColors)}
                is Switch -> {fontSize(v,14f);v.thumbTintList=checkedColors;v.trackTintList=ColorStateList.valueOf(if(ui.nova)ui.edge else DesktopUi.HEADER);v.setTextColor(textColors)}
                is EditText -> {
                    fontSize(v,16f,12f);v.setTextColor(DesktopUi.TEXT);v.setHintTextColor(DesktopUi.MUTED)
                    val l=v.paddingLeft;val t=v.paddingTop;val r=v.paddingRight;val b=v.paddingBottom
                    v.backgroundTintList=null
                    v.background=ui.fieldBox()
                    v.setPadding(max(l,ui.dp(6)),max(t,ui.dp(3)),max(r,ui.dp(6)),max(b,ui.dp(3)))
                }
                is ToggleButton -> {action(v,true);v.isAllCaps=false;v.stateListAnimator=null}
                is Button -> {action(v);v.isAllCaps=false;v.minWidth=0;v.minimumWidth=0;v.stateListAnimator=null;v.translationZ=0f}
                is CheckedTextView -> {fontSize(v,14f,12f);v.setTextColor(textColors);v.minimumHeight=ui.dp(if(ui.modern)44 else if(ui.compact)32 else 40)}
                is AnimTextView -> {
                    if(v.isClickable){action(v);v.stateListAnimator=null} else fontSize(v,15f)
                }
                is TextView -> fontSize(v)
                is SeekBar -> {v.thumbTintList=ColorStateList.valueOf(ui.accent);v.progressTintList=ColorStateList.valueOf(ui.accent);v.progressBackgroundTintList=ColorStateList.valueOf(DesktopUi.HEADER)}
                is ProgressBar -> {v.progressTintList=ColorStateList.valueOf(ui.accent);v.indeterminateTintList=ColorStateList.valueOf(ui.accent)}
                is Spinner -> {v.setPopupBackgroundDrawable(ui.box(DesktopUi.TABLE,DesktopUi.EDGE));v.backgroundTintList=ColorStateList.valueOf(DesktopUi.MUTED)}
                is ListView -> v.setBackgroundColor(if(ui.modern)ui.canvas else DesktopUi.TABLE)
                is RecyclerView -> {
                    v.setBackgroundColor(if(ui.modern)ui.canvas else DesktopUi.TABLE)
                    if(v.getTag(R.id.dotcraft_skin_listener)!=true){
                        v.setTag(R.id.dotcraft_skin_listener,true)
                        v.addOnChildAttachStateChangeListener(object:RecyclerView.OnChildAttachStateChangeListener{
                            override fun onChildViewAttachedToWindow(view:View){style(view)}
                            override fun onChildViewDetachedFromWindow(view:View){}
                        })
                    }
                }
            }
            if(v is ViewGroup){for(i in 0 until v.childCount)style(v.getChildAt(i))}
        }
        style(root)
    }
}
