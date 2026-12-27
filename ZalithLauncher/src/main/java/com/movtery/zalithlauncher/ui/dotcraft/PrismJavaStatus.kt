package com.movtery.zalithlauncher.ui.dotcraft

import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.unpack.OptionalRuntimeInstaller
import com.movtery.zalithlauncher.launch.GameRuntimeResolver
import net.kdt.pojavlaunch.multirt.Runtime
import kotlin.math.roundToInt

/** Inventory health is read-only and uses the same checks as the game launcher, not a simulated Java test. */
object PrismJavaStatus {
    enum class State { READY, DOWNLOADABLE, MISSING, BROKEN }
    data class Row(val major:Int,val state:State,val names:List<String>,val bytes:Long)
    fun rows(runtimes:List<Runtime>,usable:(Runtime)->Boolean=GameRuntimeResolver::isUsable,
             canInstall:(Int)->Boolean=OptionalRuntimeInstaller::canInstall,
             size:(Int)->Long=OptionalRuntimeInstaller::downloadSize):List<Row> =
        listOf(8,17,21,25).map { major ->
            val same = runtimes.filter { it.javaVersion==major || it.name=="Internal-$major" }
            val ready=same.filter{it.javaVersion==major&&usable(it)}
            val state=when {
                ready.isNotEmpty()->State.READY
                canInstall(major)->State.DOWNLOADABLE
                same.isNotEmpty()->State.BROKEN
                else->State.MISSING
            }
            Row(major,state,same.map{it.name},if(state==State.DOWNLOADABLE)size(major)else 0L)
        }
    fun add(ui:DesktopUi,parent:LinearLayout,runtimes:List<Runtime>,requestInstall:(Int)->Unit){
        val g=ui.group(parent,ui.tr("Runtime readiness","Готовность Java"))
        ui.line(g,ui.tr("Minecraft chooses the Java version it requires. Java 16 can use 17. Missing supported ARM64 runtimes can be downloaded automatically on launch or here.",
            "Minecraft выбирает нужную Java. Для Java 16 подходит 17. Поддерживаемые среды ARM64 скачиваются автоматически при запуске или здесь."))
        rows(runtimes).forEach { x ->
            val row=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(7),ui.dp(4),ui.dp(5),ui.dp(4));background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE,2)}
            row.addView(ImageView(ui.context).apply{
                setImageResource(if(x.state==State.READY)R.drawable.dc_prism_status_good else if(x.state==State.DOWNLOADABLE)R.drawable.dc_prism_java else R.drawable.dc_prism_status_bad)
                scaleType=ImageView.ScaleType.FIT_CENTER
            },LinearLayout.LayoutParams(ui.dp(22),ui.dp(22)).apply{marginEnd=ui.dp(7)})
            val info=ui.col()
            info.addView(ui.text("Java "+x.major,13,DesktopUi.TEXT,true))
            val status=when(x.state){
                State.READY->ui.tr("Ready","Готова")
                State.DOWNLOADABLE->ui.tr("Download available","Доступна загрузка")
                State.MISSING->ui.tr("Not installed","Не установлена")
                State.BROKEN->ui.tr("Needs repair","Нужна проверка")
            }
            info.addView(ui.text(status,12,if(x.state==State.READY)DesktopUi.GREEN else if(x.state==State.DOWNLOADABLE)DesktopUi.BLUE else DesktopUi.MUTED))
            if(x.names.isNotEmpty()) info.addView(ui.text(x.names.joinToString(" · "),11,DesktopUi.MUTED))
            row.addView(info,LinearLayout.LayoutParams(0,-2,1f))
            if(x.state==State.DOWNLOADABLE){
                val amount=(x.bytes.toDouble()/1048576).roundToInt()
                val button=ui.button(ui.tr("Download","Скачать")+"\n$amount MiB"){requestInstall(x.major)}.apply{
                    contentDescription=ui.tr("Download Java ","Скачать Java ")+x.major
                }
                row.addView(button,LinearLayout.LayoutParams(ui.dp(90),ui.dp(46)).apply{marginStart=ui.dp(4)})
            }
            g.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=ui.dp(4)})
        }
        ui.line(g,ui.tr("This checks installed release metadata, CPU architecture and the JVM library. It does not execute Java or guarantee game compatibility.",
            "Проверяются сведения о Java, архитектура и наличие библиотеки JVM. Это не запуск Java и не гарантия совместимости игры."))
    }
}
