package com.movtery.zalithlauncher.ui.dotcraft

import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.version.Version

/** A compact native index of the actual tools. No simulated benchmarks or fake download content. */
object PrismReviewTools {
    fun show(owner:Fragment, version:Version?, onChanged:()->Unit={}) {
        val activity=owner.requireActivity()
        val ui=DesktopUi(activity)
        val valid=version?.takeIf{it.isValid()}
        val body=ui.col().apply {
            setPadding(ui.dp(if(ui.modern)10 else 6),ui.dp(4),ui.dp(if(ui.modern)10 else 6),ui.dp(5))
        }
        val dialog=PrismAlertDialog.Builder(activity).setTitle(ui.tr("Game tools","Игровые инструменты"))
            .setView(ui.scrolling(body)).setPositiveButton(ui.tr("Close","Закрыть"),null).create()
        if(ui.modern){
            val current=ui.col().apply{
                background=ui.box(DesktopUi.MODERN_SURFACE,DesktopUi.MODERN_SURFACE,12)
                setPadding(ui.dp(12),ui.dp(9),ui.dp(12),ui.dp(10))
            }
            current.addView(ui.text(ui.tr("SELECTED INSTANCE","ВЫБРАННАЯ СБОРКА"),11,DesktopUi.MUTED,true))
            current.addView(ui.text(valid?.getVersionName()?:ui.tr("No instance","Нет сборки"),16,DesktopUi.TEXT,true),
                LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(3)})
            if(valid==null)ui.line(current,ui.tr("Select a game to use its tools.","Выберите сборку для игровых инструментов."))
            body.addView(current,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(10)})
        }else ui.line(body,ui.tr("Selected instance: ","Выбранная сборка: ")+(valid?.getVersionName()
            ?:ui.tr("None; select an instance for per-game tools.","Нет; выберите сборку для игровых инструментов.")))
        fun section(label:String){
            if(ui.modern)body.addView(ui.text(label,12,DesktopUi.MUTED,true).apply{
                setPadding(ui.dp(7),ui.dp(8),0,ui.dp(5))
            },LinearLayout.LayoutParams(-1,-2))
        }
        fun entry(title:String,subtitle:String,icon:Int,enabled:Boolean=true,action:()->Unit) {
            val row=ui.row().apply {
                setPadding(ui.dp(if(ui.modern)9 else 6),ui.dp(if(ui.modern)9 else 7),ui.dp(if(ui.modern)9 else 6),ui.dp(if(ui.modern)9 else 7))
                gravity=Gravity.CENTER_VERTICAL;minimumHeight=ui.dp(if(ui.modern)60 else 48)
                background=if(ui.modern)ui.clickBox(DesktopUi.MODERN_BG,DesktopUi.MODERN_BG) else ui.clickBox(DesktopUi.TABLE,DesktopUi.TABLE)
                isEnabled=enabled;isFocusable=enabled;contentDescription=title
                androidx.core.view.ViewCompat.setStateDescription(this,subtitle)
                if(enabled)setOnClickListener{dialog.dismiss();action()}
            }
            val glyph=ImageView(activity).apply{
                setImageResource(icon);scaleType=ImageView.ScaleType.FIT_CENTER
                alpha=if(enabled)1f else .45f;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            if(ui.modern){
                val tile=FrameLayout(activity).apply{
                    background=ui.box(DesktopUi.MODERN_ELEVATED,DesktopUi.MODERN_ELEVATED,9)
                    addView(glyph,FrameLayout.LayoutParams(ui.dp(22),ui.dp(22),Gravity.CENTER))
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
                row.addView(tile,LinearLayout.LayoutParams(ui.dp(40),ui.dp(40)).apply{marginEnd=ui.dp(10)})
            }else row.addView(glyph,LinearLayout.LayoutParams(ui.dp(22),ui.dp(22)).apply{marginEnd=ui.dp(9)})
            val labels=ui.col().apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS}
            labels.addView(ui.text(title,14,if(enabled)DesktopUi.TEXT else DesktopUi.MUTED,ui.modern))
            labels.addView(ui.text(subtitle,12,DesktopUi.MUTED).apply{setPadding(0,ui.dp(3),0,0)})
            row.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
            if(ui.modern)row.addView(ui.text("›",22,if(enabled)DesktopUi.BLUE else DesktopUi.MUTED).apply{
                gravity=Gravity.CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(ui.dp(22),-2).apply{marginStart=ui.dp(3)})
            body.addView(row,LinearLayout.LayoutParams(-1,-2))
        }
        section(ui.tr("PER-INSTANCE TOOLS","ИНСТРУМЕНТЫ СБОРКИ"))
        entry(ui.tr("Game Booster","Game Booster"),ui.tr("Compare real benchmark runs and tune an isolated instance","Сравнение реальных замеров и оптимизация отдельной сборки"),R.drawable.dc_prism_settings,valid!=null){PrismBoosterDialog.show(activity,valid,onChanged)}
        entry(ui.tr("Compatibility wizard","Мастер совместимости"),ui.tr("Check Java, renderers and driver recommendations","Проверка Java, рендереров и рекомендаций драйвера"),R.drawable.dc_prism_java,valid!=null){PrismCompatibilityWizard.show(activity,valid)}
        fun optimized()=entry(ui.tr("Optimized modpacks","Оптимизированные сборки"),ui.tr("Find performance and quality packs on Modrinth","Подбор сборок для FPS и качества на Modrinth"),R.drawable.dc_prism_centralmods){PrismOptimizedPacks.show(activity)}
        if(!ui.modern)optimized()
        entry(ui.tr("Recovery center","Центр восстановления"),ui.tr("Diagnose errors and safely check game files","Диагностика ошибок и безопасная проверка файлов игры"),R.drawable.dc_prism_log,valid!=null){PrismRecoveryDialog.show(activity,valid)}
        if(ui.modern){
            ui.rule(body)
            section(ui.tr("LAUNCHER TOOLS","ИНСТРУМЕНТЫ ЛАУНЧЕРА"))
            optimized()
        }
        entry(ui.tr("Mobile options","Мобильные настройки"),ui.tr("Device, display, memory and power options","Устройство, экран, память и энергопотребление"),R.drawable.dc_prism_instance_settings){PrismMobileOptionsDialog.show(activity)}
        if(!ui.modern)ui.rule(body)
        entry(ui.tr("Screenshots and recordings","Скриншоты и записи"),ui.tr("Open the media gallery","Открыть галерею игровых медиа"),R.drawable.dc_prism_screenshots){PrismMediaManager.show(owner,valid?.getGameDir())}
        dialog.show()
    }
}
