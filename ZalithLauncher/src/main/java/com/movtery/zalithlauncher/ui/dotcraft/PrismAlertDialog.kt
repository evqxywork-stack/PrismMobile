package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R
import kotlin.math.min

/**
 * Native Prism-style modal, retaining AppCompat's dialog controller, choice lists, keyboard,
 * button callbacks and scroll handling. Unlike an OnShow wrapper, the attach hook does not
 * overwrite callers' own show listeners (e.g. validation dialogs).
 */
object PrismAlertDialog {
    class Builder @JvmOverloads constructor(context:Context, themeResId:Int=R.style.CustomAlertDialogTheme)
        : AlertDialog.Builder(context,if(themeResId==0) R.style.CustomAlertDialogTheme else themeResId) {
        override fun create(): AlertDialog {
            val dialog=super.create()
            val decor=dialog.window?.decorView
            decor?.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
                override fun onViewAttachedToWindow(view:View) { view.post { if(dialog.isShowing) PrismAlertDialog.apply(dialog) } }
                override fun onViewDetachedFromWindow(view:View) {}
            })
            return dialog
        }
        override fun show():AlertDialog=super.show().also{PrismAlertDialog.apply(it)}
    }

    @JvmStatic fun apply(dialog:AlertDialog) {
        val window=dialog.window?:return
        val root=window.decorView
        val ui=DesktopUi(dialog.context)
        val metrics=dialog.context.resources.displayMetrics
        PrismSkin.apply(root)
        window.setBackgroundDrawable(if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,if(ui.nova)24 else 16,DesktopUi.MODERN_ELEVATED) else dialog.context.getDrawable(R.drawable.dialog_background))
        // A phone can be much narrower than a conventional desktop modal. Let height and
        // Android's scroll/stacking mechanics remain adaptive and keep the modal inside its window.
        val available=(metrics.widthPixels-ui.dp(20)).coerceAtLeast(1)
        val message=dialog.findViewById<TextView>(android.R.id.message)?.text?.toString().orEmpty()
        val custom=dialog.findViewById<View>(androidx.appcompat.R.id.customPanel)?.visibility==View.VISIBLE
        val desired=when{
            custom || message.length>480 -> 540
            dialog.listView!=null -> 390
            else -> 420
        }
        window.setLayout(min(available,ui.dp(desired)),WindowManager.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.CENTER)

        dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.apply{
            setTextColor(DesktopUi.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP,if(ui.modern)17f else 14f)
            typeface=Typeface.create(typeface,if(ui.modern)Typeface.BOLD else Typeface.NORMAL)
            setSingleLine(false)
            maxLines=4
            includeFontPadding=true
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply{
            val details=text.toString().contains("\n\tat ") || text.toString().contains("\nCaused by:")
            if(details) typeface=Typeface.MONOSPACE
            setTextColor(DesktopUi.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP,if(details)12f else 13f)
            includeFontPadding=true
            setTextIsSelectable(true)
        }
        listOf(AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE).forEach{id->
            dialog.getButton(id)?.apply{
                val primary=id==AlertDialog.BUTTON_POSITIVE
                setTextColor(if(ui.modern)android.content.res.ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(DesktopUi.MUTED,if(primary)DesktopUi.MODERN_INK else DesktopUi.TEXT)) else android.content.res.ColorStateList.valueOf(DesktopUi.TEXT))
                setTextSize(TypedValue.COMPLEX_UNIT_SP,13f)
                isAllCaps=false
                setSingleLine(false)
                maxLines=2
                minWidth=ui.dp(68)
                minimumHeight=ui.dp(if(ui.modern)44 else if(ui.compact)34 else 42)
                minHeight=ui.dp(if(ui.modern)44 else if(ui.compact)34 else 42)
                setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(5))
                backgroundTintList=null
                stateListAnimator=null
                background=ui.commandBox(primary)
                if(ui.nova)ui.animatePress(this)
            }
        }
        dialog.listView?.apply {
            setBackgroundColor(if(ui.modern)ui.surface else DesktopUi.TABLE)
            divider=ui.box(DesktopUi.EDGE,DesktopUi.EDGE,0)
            dividerHeight=ui.dp(if(ui.modern)0 else 1)
            setPadding(ui.dp(5),ui.dp(4),ui.dp(5),ui.dp(4))
            clipToPadding=false
            val choiceMode=choiceMode
            fun styleRows(){
                for(i in 0 until childCount){
                    val child=getChildAt(i)
                    if(child.getTag(R.id.prism_menu_styled)==true)continue
                    child.setTag(R.id.prism_menu_styled,true)
                    PrismSkin.apply(child)
                    child.minimumHeight=ui.dp(if(ui.modern)48 else 44)
                    val text=if(child is TextView)child else child.findViewById<TextView>(android.R.id.text1)
                    text?.apply{
                        setTextSize(TypedValue.COMPLEX_UNIT_SP,13f);setTextColor(DesktopUi.TEXT)
                        setSingleLine(false);maxLines=5
                        gravity=Gravity.CENTER_VERTICAL
                        if(this is android.widget.CheckedTextView && choiceMode!=android.widget.ListView.CHOICE_MODE_NONE){
                            checkMarkDrawable=dialog.context.getDrawable(if(choiceMode==android.widget.ListView.CHOICE_MODE_SINGLE)R.drawable.dc_qt_radio else R.drawable.dc_qt_check)
                        }
                    }
                }
            }
            post{styleRows()}
            addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_->styleRows() }
        }
    }
}
