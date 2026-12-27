package com.movtery.zalithlauncher.ui.dotcraft

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.feature.appearance.LauncherIconManager
import com.movtery.zalithlauncher.feature.appearance.LauncherIconManager.Mode

/** Native chooser: preview actual Android icon drawables, then apply one explicit alias selection. */
object LauncherIconControl {
    private fun title(ui: DesktopUi, mode: Mode) = when(mode) {
        Mode.MOBILE -> "Prism Mobile"
        Mode.CLASSIC -> ui.tr("Original Prism logo", "Оригинальная иконка Prism")
        Mode.GRASS -> ui.tr("Classic grass block", "Классический блок травы")
        Mode.MINIMAL -> ui.tr("Minimal cube", "Минималистичный куб")
    }
    private fun subtitle(ui: DesktopUi, mode: Mode) = when(mode) {
        Mode.MOBILE -> ui.tr("Default · independent Android launcher", "По умолчанию · собственная иконка")
        Mode.CLASSIC -> ui.tr("Prism Launcher artwork · CC BY-SA 4.0", "Иконка Prism Launcher · CC BY-SA 4.0")
        Mode.GRASS -> ui.tr("Original geometric voxel art", "Оригинальный рисунок в стиле блоков")
        Mode.MINIMAL -> ui.tr("Blue outline on dark background", "Голубой контур на тёмном фоне")
    }

    fun add(ui: DesktopUi, parent: LinearLayout, onChanged: () -> Unit = {}) {
        val current=LauncherIconManager.current(ui.context)
        val summary=ui.row().apply { gravity=Gravity.CENTER_VERTICAL }
        val icon=ImageView(ui.context).apply { setImageResource((current ?: Mode.MOBILE).icon); importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        summary.addView(icon,LinearLayout.LayoutParams(ui.dp(42),ui.dp(42)).apply { marginEnd=ui.dp(8) })
        summary.addView(ui.text(current?.let{title(ui,it)} ?: ui.tr("Choose an icon","Выберите иконку"),13,DesktopUi.TEXT,true),LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(summary,LinearLayout.LayoutParams(-1,-2))
        ui.addButton(parent,ui.tr("Choose app icon", "Выбрать иконку приложения")) { show(ui,onChanged) }
        ui.line(parent,ui.tr("Changes the Android launcher icon only. Your instance shortcuts, saved settings and app name are unchanged. Some home launchers cache icons.", "Меняет только иконку в Android. Ярлыки сборок, настройки и название приложения сохраняются. Рабочий стол может обновить иконку не сразу."))
    }

    fun show(ui: DesktopUi, onChanged: () -> Unit = {}): AlertDialog {
        var selected=LauncherIconManager.current(ui.context) ?: Mode.MOBILE
        val rows=linkedMapOf<Mode, Pair<LinearLayout,android.widget.TextView>>()
        val body=ui.col().apply { setPadding(ui.dp(9),ui.dp(4),ui.dp(9),ui.dp(6)) }
        fun update() {
            for((mode,views) in rows) {
                val (row,check)=views
                row.isSelected=mode==selected
                row.background=ui.clickBox(if(mode==selected)DesktopUi.SELECT else DesktopUi.PANEL,if(mode==selected)DesktopUi.BLUE else DesktopUi.EDGE)
                check.text=if(mode==selected)"✓" else "○"
                check.setTextColor(if(mode==selected)DesktopUi.BLUE else DesktopUi.MUTED)
            }
        }
        for(mode in Mode.entries) {
            val row=ui.row().apply {
                gravity=Gravity.CENTER_VERTICAL
                setPadding(ui.dp(9),ui.dp(7),ui.dp(9),ui.dp(7))
                isFocusable=true;isClickable=true
                contentDescription=title(ui,mode)
            }
            row.addView(ImageView(ui.context).apply{setImageResource(mode.icon);importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(ui.dp(44),ui.dp(44)).apply{marginEnd=ui.dp(10)})
            val labels=ui.col().apply{
                addView(ui.text(title(ui,mode),14,DesktopUi.TEXT,true),LinearLayout.LayoutParams(-1,-2))
                addView(ui.text(subtitle(ui,mode),12,DesktopUi.MUTED),LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(3)})
            }
            row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
            val check=ui.text("○",18,DesktopUi.MUTED,true).apply{gravity=Gravity.CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO}
            row.addView(check,LinearLayout.LayoutParams(ui.dp(26),-1))
            row.setOnClickListener { selected=mode;update() }
            rows[mode]=row to check
            body.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin=ui.dp(4) })
        }
        update()
        ui.line(body,ui.tr("Prism Mobile is an unofficial independent project, not affiliated with Prism Launcher. The app name stays Prism Mobile.", "Prism Mobile — независимый неофициальный проект, не связанный с Prism Launcher. Название приложения останется Prism Mobile."))
        val scroll=ui.scrolling(body)
        val available=(ui.context.resources.displayMetrics.heightPixels-ui.dp(130)).coerceIn(ui.dp(120),ui.dp(420))
        val host=ui.col().apply { addView(scroll,LinearLayout.LayoutParams(-1,available)) }
        val dialog=PrismAlertDialog.Builder(ui.context)
            .setTitle(ui.tr("Android app icon", "Иконка приложения Android"))
            .setView(host)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(ui.tr("Apply", "Применить"),null)
            .create()
        dialog.setOnShowListener {
            PrismAlertDialog.apply(dialog)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (LauncherIconManager.select(ui.context,selected)) {
                    Toast.makeText(ui.context,ui.tr("Icon changed. Android may refresh it after a short delay.", "Иконка изменена. Android может обновить её с небольшой задержкой."),Toast.LENGTH_LONG).show()
                    dialog.dismiss();onChanged()
                } else {
                    Toast.makeText(ui.context,ui.tr("Could not change icon safely. Try again.", "Не удалось безопасно изменить иконку. Попробуйте ещё раз."),Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
        return dialog
    }
}
