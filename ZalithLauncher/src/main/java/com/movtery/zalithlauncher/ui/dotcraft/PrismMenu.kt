package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import com.movtery.zalithlauncher.R

/** A real anchored desktop-style menu, with mobile touch rows and a bounded scrolling viewport. */
class PrismMenu private constructor(
    private val anchor: View,
    title: String,
    items: List<Item>,
    widthDp: Int
) {
    data class Item(
        val label: String,
        val icon: Int = 0,
        val description: String = "",
        val enabled: Boolean = true,
        val selected: Boolean = false,
        val separator: Boolean = false,
        val shortcut: String = "",
        val action: () -> Unit
    )
    private val ui = DesktopUi(anchor.context)
    val contentView: LinearLayout = ui.col().apply {
        background = if(ui.modern)ui.modernBox(DesktopUi.MODERN_SURFACE,if(ui.nova)20 else 12,if(ui.nova)DesktopUi.MODERN_SURFACE else DesktopUi.MODERN_ELEVATED)else ui.box(DesktopUi.PANEL, DesktopUi.EDGE, 1)
        setPadding(ui.dp(if(ui.modern)6 else 3), ui.dp(if(ui.modern)6 else 3), ui.dp(if(ui.modern)6 else 3), ui.dp(if(ui.modern)6 else 3))
    }
    private val rows = ui.col()
    private val focusRows=mutableListOf<View>()
    private val scroller = ScrollView(anchor.context).apply {
        isFillViewport = false
        isVerticalScrollBarEnabled = true
        clipToPadding = false
        addView(rows, FrameLayout.LayoutParams(-1, -2))
    }
    private val popup = PopupWindow(contentView, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
    var width = 0; private set
    var height = 0; private set
    val isShowing: Boolean get() = popup.isShowing

    init {
        val heading = ui.text(title, if(ui.modern)14 else 12, if(ui.modern)DesktopUi.TEXT else DesktopUi.MUTED, ui.modern).apply {
            setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4))
        }
        contentView.addView(heading, LinearLayout.LayoutParams(-1, -2))
        ui.rule(contentView)
        items.forEach { item ->
            if (item.separator) ui.rule(rows)
            val row = ui.row().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6))
                minimumHeight = ui.dp(if(ui.modern)44 else if(PrismLayoutDensity.get(anchor.context)==PrismLayoutDensity.Mode.DESKTOP && ui.compact)40 else 44)
                background = if(ui.modern)ui.flatRow(item.selected) else DesktopInput.states(this,if(item.selected) DesktopUi.SELECT else DesktopUi.PANEL)
                alpha = if(item.enabled) 1f else .50f
                isFocusable = item.enabled
                isEnabled = item.enabled
                isSelected = item.selected
                contentDescription = item.label
                androidx.core.view.ViewCompat.setStateDescription(this,item.description.takeIf{it.isNotBlank()})
            }
            if(item.icon != 0) row.addView(ImageView(anchor.context).apply {
                setImageResource(ui.iconRes(item.icon))
                isEnabled=item.enabled
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(ui.dp(22), ui.dp(22)).apply{marginEnd=ui.dp(10)})
            val labels = ui.col().apply {
                isEnabled=item.enabled
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            labels.addView(ui.text(item.label, 13, DesktopUi.TEXT, false).apply{isEnabled=item.enabled}, LinearLayout.LayoutParams(-1, -2))
            if(item.description.isNotBlank()) labels.addView(ui.text(item.description, 11, DesktopUi.MUTED).apply {
                setPadding(0, ui.dp(3), 0, 0)
                isEnabled=item.enabled
            }, LinearLayout.LayoutParams(-1, -2))
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            if(item.shortcut.isNotBlank())row.addView(ui.text(item.shortcut,11,DesktopUi.MUTED).apply {
                gravity=Gravity.END or Gravity.CENTER_VERTICAL;maxLines=1
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(-2,-2).apply{marginStart=ui.dp(12)})
            if(item.selected) row.addView(ui.text("✓", 15, ui.accent, true).apply {
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isEnabled=item.enabled
                gravity=Gravity.CENTER
            },LinearLayout.LayoutParams(ui.dp(20),-2))
            if(item.enabled){
                focusRows.add(row)
                DesktopInput.pointer(row)
                row.setOnClickListener { dismiss(); item.action() }
                row.setOnKeyListener{_,key,event->
                    if(event.action!=KeyEvent.ACTION_DOWN)return@setOnKeyListener false
                    val index=focusRows.indexOf(row)
                    when(key){
                        KeyEvent.KEYCODE_ESCAPE->{dismiss();true}
                        KeyEvent.KEYCODE_DPAD_DOWN,KeyEvent.KEYCODE_DPAD_UP,KeyEvent.KEYCODE_MOVE_HOME,KeyEvent.KEYCODE_MOVE_END->{
                            val next=when(key){KeyEvent.KEYCODE_MOVE_HOME->0;KeyEvent.KEYCODE_MOVE_END->focusRows.lastIndex;KeyEvent.KEYCODE_DPAD_DOWN->(index+1).coerceAtMost(focusRows.lastIndex);else->(index-1).coerceAtLeast(0)}
                            focusRows.getOrNull(next)?.requestFocus();true
                        }
                        KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER->{if(event.repeatCount==0)row.performClick();true}
                        else->false
                    }
                }
            }
            rows.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        contentView.addView(scroller, LinearLayout.LayoutParams(-1,-2))
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.isOutsideTouchable = true
        popup.isFocusable = true
        popup.elevation = ui.dp(3).toFloat()
        popup.inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        val detachListener=object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(view:View){}
            override fun onViewDetachedFromWindow(view:View){dismiss()}
        }
        anchor.addOnAttachStateChangeListener(detachListener)
        popup.setOnDismissListener {
            anchor.removeOnAttachStateChangeListener(detachListener)
            if(anchor.getTag(R.id.prism_active_menu)===this) anchor.setTag(R.id.prism_active_menu,null)
        }
        val visible=android.graphics.Rect()
        anchor.getWindowVisibleDisplayFrame(visible)
        val screenWidth=visible.width().takeIf{it>0}?:anchor.resources.displayMetrics.widthPixels
        width=minOf(ui.dp(widthDp),(screenWidth-ui.dp(12)).coerceAtLeast(1))
        contentView.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        val desired=contentView.measuredHeight
        val available=popup.getMaxAvailableHeight(anchor,ui.dp(3),false).coerceAtLeast(ui.dp(100))
        height=minOf(desired,(available-ui.dp(8)).coerceAtLeast(ui.dp(90)))
        if(height<desired)scroller.layoutParams=LinearLayout.LayoutParams(-1,0,1f)
        popup.width=width
        popup.height=height
    }

    private fun show(){
        val loc=IntArray(2)
        anchor.getLocationOnScreen(loc)
        val visible=android.graphics.Rect()
        anchor.getWindowVisibleDisplayFrame(visible)
        val screenRight=visible.right.takeIf{it>visible.left}?:anchor.resources.displayMetrics.widthPixels
        val x=(screenRight-ui.dp(6)-width-loc[0]).coerceAtMost(0)
        anchor.setTag(R.id.prism_active_menu,this)
        popup.showAsDropDown(anchor,x,ui.dp(3),Gravity.LEFT)
        if(!anchor.isInTouchMode)focusRows.firstOrNull()?.requestFocus()
    }
    fun dismiss(){popup.dismiss()}
    companion object {
        @JvmStatic fun show(anchor:View,title:String,items:List<Item>,widthDp:Int=344):PrismMenu {
            active(anchor)?.dismiss()
            return PrismMenu(anchor,title,items,widthDp).also{it.show()}
        }
        @JvmStatic fun active(anchor:View):PrismMenu?=anchor.getTag(R.id.prism_active_menu) as? PrismMenu
    }
}
