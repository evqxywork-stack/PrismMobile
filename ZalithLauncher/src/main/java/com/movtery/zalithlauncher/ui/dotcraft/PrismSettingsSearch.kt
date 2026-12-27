package com.movtery.zalithlauncher.ui.dotcraft

import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.doOnLayout
import com.movtery.zalithlauncher.R
import java.util.Locale

/** Search is an index of real settings: choosing a result navigates to its page and field. */
object PrismSettingsSearch {
    data class Entry(val page: Int, val tab: Int, val en: String, val ru: String,
                     val aliases: String = "", val fallbackEn: String = "", val fallbackRu: String = "") {
        fun title(ui: DesktopUi) = ui.tr(en, ru)
        fun fallback(ui: DesktopUi) = ui.tr(fallbackEn, fallbackRu)
    }
    private fun e(page:Int,tab:Int,en:String,ru:String,aliases:String="",fallbackEn:String="",fallbackRu:String="") =
        Entry(page,tab,en,ru,aliases,fallbackEn,fallbackRu)
    // Split the literal catalogue into bounded methods, including after StringFog transformation.
    val entries = entryPart0() + entryPart1() + entryPart2() + entryPart3()
    private fun entryPart0() = listOf(
        e(0,0,"Mobile options","Мобильные настройки","display refresh 60 90 120 герц частота экран память ОЗУ энергия батарея gyro мышь чувствительность"),
        e(0,0,"Performance, compatibility and recovery","Производительность, совместимость и восстановление","Game Booster FPS тест бенчмарк Java рендерер ошибки сборка модпаки"),
        e(0,0,"Folders","Папки","directory директория путь storage"),
        e(0,0,"Instances","Сборки","instances versions"),
        e(0,0,"Mods","Моды","mods"),
        e(0,0,"Download cache","Кэш загрузок","cache storage"),
        e(0,0,"CurseForge","CurseForge","api key ключ модпаки"),
        e(0,0,"Number of concurrent tasks","Одновременные загрузки","download threads потоки скорость"),
        e(0,0,"Download source","Источник загрузок","mirror зеркало"),
        e(0,1,"Interface design","Дизайн интерфейса","theme modern classic современный классический тема оформление стиль"),
        e(0,1,"Launcher interface scale","Масштаб интерфейса","ui scale размер интерфейса dpi zoom", "User Interface","Интерфейс"),
        e(0,1,"App icon","Иконка приложения","logo значок логотип"),
        e(0,1,"Animations","Анимации","transition"),
        e(0,1,"Show detailed resource names","Полные имена ресурсов"),
        e(0,1,"Cache resource images","Кэш изображений"),
        e(0,1,"Verify libraries","Проверка библиотек","integrity"),
        e(0,1,"Verify version manifest","Проверка манифеста","integrity"),
        e(0,1,"Ignore display cutout","Игнорировать вырез","notch камера")
    )
    private fun entryPart1() = listOf(
        e(0,2,"Enable launch log","Логирование","log console crash ошибка журнал"),
        e(0,2,"Close launcher after startup","Закрывать лаунчер после запуска","quit exit"),
        e(1,0,"Smart optimization","Умная оптимизация","profile производительность fps"),
        e(1,0,"Render resolution","Разрешение рендера","resolution 1920 1080 масштаб stretch растянуть","Game window","Окно игры"),
        e(1,0,"Separate game folders (instance isolation)","Изоляция игровых папок","profiles isolation"),
        e(1,0,"Show FPS overlay","Показывать FPS","fps счетчик"),
        e(1,0,"Show memory overlay","Показывать память","ram"),
        e(1,0,"Performance monitor","Мониторинг производительности","fps monitor оверлей график размер прозрачность"),
        e(1,0,"Floating settings button","Плавающая кнопка настроек","gear шестеренка значок кнопка","Game time and overlays","Игровое время и оверлеи"),
        e(1,0,"Overlay refresh rate","Частота обновления","refresh ms"),
        e(1,1,"Sustained performance","Устойчивая производительность","sustained fps"),
        e(1,1,"VSync","VSync","вертикальная синхронизация"),
        e(1,1,"Alternative rendering surface","Альтернативная поверхность","texture surface"),
        e(2,0,"Maximum memory allocation","Максимальная память","ram heap ОЗУ оперативная память"),
        e(2,0,"Java runtime","Среда Java","jre jvm джава 8 17 21 25")
    )
    private fun entryPart2() = listOf(
        e(2,0,"Automatic runtime selection","Автоматический подбор","autodetect Java"),
        e(2,0,"Java sandbox","Песочница Java"),
        e(2,0,"JVM arguments:","Аргументы JVM:","java flags флаги аргументы"),
        e(2,1,"Runtime readiness","Готовность Java","java jre 8 17 21 25 скачать диагностика"),
        e(2,1,"Import Java runtime (.tar.xz)","Импорт Java (.tar.xz)","import"),
        e(2,1,"Manage installed Java runtimes","Управление Java","удалить runtime"),
        e(3,0,"Automatic Minecraft language","Автоязык Minecraft","locale language язык"),
        e(3,0,"Game language","Язык игры","locale language"),
        e(4,0,"Renderer","Рендерер","render графика OpenGL Vulkan Zink GL4ES"),
        e(4,0,"Graphics driver","Графический драйвер","Turnip Adreno GPU драйвер"),
        e(4,0,"Prefer system Vulkan driver","Системный Vulkan-драйвер","system vulkan"),
        e(4,0,"VSync in Zink","VSync в Zink"),
        e(5,0,"Edit touch controls","Редактор управления","layout controls раскладка сенсор"),
        e(5,0,"Button scale","Размер кнопок","touch"),
        e(5,0,"Mouse sensitivity","Чувствительность мыши","mouse cursor")
    )
    private fun entryPart3() = listOf(
        e(5,0,"Pointer scale","Размер курсора","mouse cursor"),
        e(5,0,"Virtual mouse at launch","Виртуальная мышь при запуске"),
        e(5,0,"Disable gestures","Отключить жесты"),
        e(5,0,"Disable double tap","Отключить двойное касание"),
        e(5,0,"Long press delay","Задержка долгого нажатия"),
        e(5,0,"Gyroscope","Гироскоп","gyro"),
        e(5,0,"Gyro sensitivity","Чувствительность гироскопа"),
        e(5,0,"Gyro smoothing","Сглаживание гироскопа"),
        e(5,0,"Invert gyro X","Инверсия X"),
        e(5,0,"Invert gyro Y","Инверсия Y"),
        e(5,0,"Gamepad dead zone","Мёртвая зона геймпада","gamepad controller joystick"),
        e(6,0,"Accounts","Аккаунты","microsoft offline profile login вход учетная запись"),
        e(7,0,"Dump shaders","Дамп шейдеров","debug"),
        e(7,0,"Big-core CPU affinity","Использовать большие ядра CPU","performance процессор"),
        e(7,0,"Touch controller vibration","Вибрация контроллера","haptics")
    )


    private fun normalize(text:String)=text.lowercase(Locale.ROOT).replace('ё','е')
    fun match(query:String,nova:Boolean=false):List<Entry> {
        val available=if(nova)this.entries.filter{it.en!="Automatic runtime selection"}.map{entry->
            when(entry.en){
                "Mobile options"->entry.copy(en="Power and thermal settings",ru="Питание и нагрев",aliases="battery energy thermal fps батарея профиль нагрев")
                "Java runtime"->entry.copy(aliases=entry.aliases+" autodetect auto автоподбор спрашивать автоматический подбор")
                else->entry
            }
        }+listOf(
            e(4,0,"Display refresh rate","Частота экрана","60 90 120 Hz герц"),
            e(2,0,"Memory recommendation","Подбор ОЗУ","heap ram память"),
            e(5,0,"Advanced sensitivity","Расширенная чувствительность","ось мышь гироскоп"),
            e(8,1,"Storage health","Состояние хранилища","cache cleanup"),
            e(8,1,"Settings backup","Резервная копия настроек","export import")
        )else this.entries
        val terms=normalize(query).trim().split(Regex("\\s+")).filter{it.isNotBlank()}
        if(terms.isEmpty())return available.distinctBy{it.en}
        return available.distinctBy{it.en}.filter { entry -> terms.all{normalize(entry.en+" "+entry.ru+" "+entry.aliases).contains(it)} }
            .sortedByDescending { entry ->
                val q=normalize(query).trim()
                when {normalize(entry.en)==q||normalize(entry.ru)==q->3
                    normalize(entry.en).startsWith(q)||normalize(entry.ru).startsWith(q)->2
                    normalize(entry.en).contains(q)||normalize(entry.ru).contains(q)->1; else->0}
            }
    }
    private val pageNames=listOf("Launcher" to "Лаунчер","Minecraft" to "Minecraft","Java" to "Java",
        "Language" to "Язык","Video" to "Графика","Controls" to "Управление","Accounts" to "Аккаунты","Experimental" to "Экспериментальные")
    private val pageIcons=listOf(R.drawable.prism_mobile_mark,R.drawable.dc_prism_minecraft,R.drawable.dc_prism_java,
        R.drawable.dc_prism_language,R.drawable.dc_prism_settings,R.drawable.dc_prism_instance_settings,
        R.drawable.dc_prism_accounts,R.drawable.dc_prism_about)
    /** Stable legacy entry IDs; Nova shows the actual new destination. */
    fun destination(e:Entry,nova:Boolean):Pair<Int,Int> {
        if(!nova)return e.page to e.tab
        return when {
            e.en in setOf("Folders","Instances","Mods","Download cache","Storage health","Settings backup")->8 to 1
            e.en in setOf("CurseForge","Number of concurrent tasks","Download source","Cache resource images","Verify libraries","Verify version manifest")->8 to 0
            e.en in setOf("Show FPS overlay","Show memory overlay","Performance monitor","Floating settings button","Overlay refresh rate")->9 to 0
            e.en in setOf("Render resolution","Sustained performance","VSync","Alternative rendering surface")->4 to 0
            e.en=="Close launcher after startup"->0 to 0
            e.en=="Touch controller vibration"->5 to 0
            e.page==3->1 to 0
            e.en=="Mobile options"||e.en=="Power and thermal settings"->1 to 0
            else->e.page to e.tab
        }
    }
    private fun breadcrumb(ui:DesktopUi,e:Entry):String {
        val (pageId,tabId)=destination(e,ui.nova)
        val page=when(pageId){8->ui.tr("Downloads & storage","Загрузки и файлы");9->ui.tr("HUD & overlay","Оверлей");else->pageNames[pageId].let{ui.tr(it.first,it.second)}}
        val tab=when(pageId){
            0->if(ui.nova)emptyList()else listOf("Features" to "Функции","User Interface" to "Интерфейс","Console" to "Консоль")
            1->if(ui.nova)emptyList()else listOf("General" to "Общие","Tweaks" to "Дополнительно")
            2->listOf("General" to "Общие","Management" to "Управление")
            8->listOf("Downloads" to "Загрузки","Folders" to "Папки")
            else-> emptyList()
        }.getOrNull(tabId)
        return if(tab==null)page else page+"  ›  "+ui.tr(tab.first,tab.second)
    }
    fun show(ui:DesktopUi, select:(Entry)->Unit):AlertDialog {
        val content=ui.col().apply{setPadding(ui.dp(7),ui.dp(4),ui.dp(7),0)}
        val input=ui.edit(ui.tr("Search settings…","Поиск настроек…")).apply{
            contentDescription=ui.tr("Search settings","Поиск настроек")
        }
        content.addView(input,LinearLayout.LayoutParams(-1,ui.dp(42)))
        val count=ui.text("",12,DesktopUi.MUTED).apply{setPadding(ui.dp(4),ui.dp(6),0,ui.dp(5))}
        content.addView(count)
        val results=ui.col()
        val scroll=ScrollView(ui.context).apply{addView(results,FrameLayout.LayoutParams(-1,-2));background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE)}
        val maxHeight=(ui.context.resources.displayMetrics.heightPixels*.45f).toInt().coerceIn(ui.dp(84),ui.dp(360))
        content.addView(scroll,LinearLayout.LayoutParams(-1,maxHeight))
        val dialog=PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Find a setting","Найти настройку"))
            .setView(content).setNegativeButton(android.R.string.cancel,null).create()
        fun render(){
            results.removeAllViews()
            val found=match(input.text.toString(),ui.nova)
            count.text=ui.tr("Results: ","Найдено: ")+found.size
            if(found.isEmpty())results.addView(ui.emptyState(ui.tr("No matching settings","Ничего не найдено")))
            found.forEachIndexed{i,e->
                val row=ui.row().apply{
                    gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(8),ui.dp(5),ui.dp(8),ui.dp(5))
                    background=ui.clickBox(if(i%2==0)DesktopUi.TABLE else DesktopUi.ALT,DesktopUi.EDGE)
                    minimumHeight=ui.dp(49);contentDescription=e.title(ui);setOnClickListener{dialog.dismiss();select(e)}
                }
                row.addView(ImageView(ui.context).apply{setImageResource(ui.iconRes(when(destination(e,ui.nova).first){8->R.drawable.nova_folder;9->R.drawable.nova_meter;else->pageIcons[e.page]}));scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(ui.dp(24),ui.dp(24)).apply{marginEnd=ui.dp(9)})
                val labels=ui.col();labels.addView(ui.text(e.title(ui),13,DesktopUi.TEXT,true));labels.addView(ui.text(breadcrumb(ui,e),11,DesktopUi.MUTED))
                row.addView(labels,LinearLayout.LayoutParams(0,-2,1f));row.addView(ui.text("›",18,DesktopUi.BLUE),LinearLayout.LayoutParams(ui.dp(16),-2))
                results.addView(row,LinearLayout.LayoutParams(-1,-2))
            }
            scroll.scrollTo(0,0)
        }
        input.doAfterTextChanged{render()};render()
        dialog.show();dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return dialog
    }

    /** Find the actual rendered field, not a second fake settings control. */
    fun reveal(root:View,ui:DesktopUi,entry:Entry):Boolean {
        fun find(v:View,label:String):View?{
            if((v is TextView && v.text.toString().equals(label,true)) || v.contentDescription?.toString()?.equals(label,true)==true)return v
            if(v is ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i),label)?.let{return it}
            return null
        }
        val target=find(root,entry.title(ui))?:find(root,entry.en)?:(if(ui.nova&&entry.en=="Render resolution")find(root,"Custom game resolution")else null)
            ?:entry.fallback(ui).takeIf{it.isNotBlank()}?.let{find(root,it)}?:return false
        target.doOnLayout {
            target.post{
                if(!target.isAttachedToWindow)return@post
                val row=if(target is android.widget.CheckBox)target else (target.parent as? View)?.takeIf{it.height in 1..ui.dp(95)}?:target
                row.requestRectangleOnScreen(Rect(0,0,row.width,row.height),true)
                val old=row.background;row.background=ui.box(DesktopUi.SELECT,DesktopUi.BLUE,3)
                row.postDelayed({if(row.isAttachedToWindow)row.background=old},1600)
            }
        }
        return true
    }
}
