package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.KeyEvent
import android.view.PointerIcon
import android.view.View

/** Desktop input behavior shared by Classic's actual native controls. */
object DesktopInput {
    private data class Binding(val key: Int, val ctrl: Boolean, val command: String, val hint: String)
    private val bindings = listOf(
        Binding(KeyEvent.KEYCODE_N, true, "add", "Ctrl+N"),
        Binding(KeyEvent.KEYCODE_O, true, "launch", "Ctrl+O"),
        Binding(KeyEvent.KEYCODE_E, true, "edit", "Ctrl+E"),
        Binding(KeyEvent.KEYCODE_D, true, "copy", "Ctrl+D"),
        Binding(KeyEvent.KEYCODE_F, true, "find", "Ctrl+F"),
        Binding(KeyEvent.KEYCODE_COMMA, true, "settings", "Ctrl+,"),
        Binding(KeyEvent.KEYCODE_L, true, "logs", "Ctrl+L"),
        Binding(KeyEvent.KEYCODE_F2, false, "rename", "F2"),
        Binding(KeyEvent.KEYCODE_F5, false, "refresh", "F5"),
        Binding(KeyEvent.KEYCODE_F1, false, "help", "F1"),
        Binding(KeyEvent.KEYCODE_FORWARD_DEL, false, "delete", "Delete")
    )
    fun command(event: KeyEvent, editingText: Boolean): String? {
        // Never steal typing, IME operations, system chords, or key repeats.
        if (editingText || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 ||
            event.isAltPressed || event.isShiftPressed || event.isMetaPressed || event.isCanceled) return null
        return bindings.firstOrNull { it.key == event.keyCode && it.ctrl == event.isCtrlPressed }?.command
    }
    fun hint(command: String): String = bindings.firstOrNull { it.command == command }?.hint.orEmpty()
    fun needsInstance(command: String) = command in setOf("launch","edit","copy","rename","delete","logs")
    /** Mouse double-click tracking survives a row rebuild, but never crosses identity or touch input. */
    class MouseClicks {
        private var previous: String? = null
        private var timestamp: Long = 0
        fun reset(){previous=null;timestamp=0}
        fun register(instance:String,mouse:Boolean,now:Long,timeout:Long):Boolean{
            val launch=mouse&&previous==instance&&now-timestamp in 0..timeout
            if(mouse&&!launch){previous=instance;timestamp=now}else reset()
            return launch
        }
    }
    fun pointer(view: View) {
        view.pointerIcon = PointerIcon.getSystemIcon(view.context, PointerIcon.TYPE_HAND)
    }
    fun states(view: View, base: Int, edge: Int = base): Drawable {
        fun shape(fill: Int, border: Int) = GradientDrawable().apply {
            setColor(fill)
            setStroke(view.resources.displayMetrics.density.toInt().coerceAtLeast(1), border)
        }
        fun tint(color: Int, amount: Int) = Color.rgb(
            (Color.red(color) + amount).coerceAtMost(255),
            (Color.green(color) + amount).coerceAtMost(255),
            (Color.blue(color) + amount).coerceAtMost(255)
        )
        return StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), shape(base, edge))
            addState(intArrayOf(android.R.attr.state_pressed), shape(DesktopUi.SELECT, DesktopUi.BLUE))
            addState(intArrayOf(android.R.attr.state_focused), shape(tint(base, 8), DesktopUi.BLUE))
            addState(intArrayOf(android.R.attr.state_hovered), shape(tint(base, 12), tint(edge, 15)))
            addState(intArrayOf(), shape(base, edge))
        }
    }
}
