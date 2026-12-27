package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Color
import android.util.AtomicFile
import android.widget.LinearLayout
import org.json.JSONObject
import java.io.File

/** Next-only appearance. Persist a bounded, atomic record so other modes are untouched. */
object PrismNextPreferences {
    enum class Accent(val color:Int) {
        BLUE(0xFF61A9D7.toInt()), MINT(0xFF70C5AE.toInt()),
        LILAC(0xFFB4A3E5.toInt()), AMBER(0xFFE0B16A.toInt()), SILVER(0xFFC1C8CE.toInt())
    }
    enum class Backdrop(val color:Int) {
        GRAPHITE(0xFF17191D.toInt()), BLACK(0xFF101214.toInt()),
        SLATE(0xFF202832.toInt())
    }
    enum class Navigation { AUTO, ICONS, FULL }
    data class Options(
        val accent:Accent=Accent.BLUE, val backdrop:Backdrop=Backdrop.GRAPHITE,
        val navigation:Navigation=Navigation.AUTO, val transparency:Int=15,
        val imageDim:Int=70, val compact:Boolean=false, val motion:Boolean=true,
        val monitor:Boolean=true,val skin:Boolean=true,val covers:Boolean=true
    ){
        val selectedColor:Int get()=blend(backdrop.color,accent.color,24)
        val panelColor:Int get()=blend(backdrop.color,0xFF383E45.toInt(),35)
        val raisedColor:Int get()=blend(backdrop.color,0xFF454B52.toInt(),45)
        val cardColor:Int get()=Color.argb((255*(100-transparency.coerceIn(0,40))/100),Color.red(panelColor),Color.green(panelColor),Color.blue(panelColor))
    }
    fun blend(base:Int,top:Int,percent:Int):Int{
        val p=percent.coerceIn(0,100);fun ch(a:Int,b:Int)=(a*(100-p)+b*p)/100
        return Color.rgb(ch(Color.red(base),Color.red(top)),ch(Color.green(base),Color.green(top)),ch(Color.blue(base),Color.blue(top)))
    }
    private fun file(c:Context)=AtomicFile(File((c.applicationContext?:c).filesDir,"prism-next-options-v1.json"))
    fun get(c:Context):Options=runCatching{
        val data=file(c).openRead().use {
            val b=ByteArray(4096);val n=it.read(b);require(n in 1 until b.size && it.read()==-1);String(b,0,n,Charsets.UTF_8)
        }
        val j=JSONObject(data)
        Options(
            runCatching{Accent.valueOf(j.optString("accent"))}.getOrDefault(Accent.BLUE),
            runCatching{Backdrop.valueOf(j.optString("backdrop"))}.getOrDefault(Backdrop.GRAPHITE),
            runCatching{Navigation.valueOf(j.optString("navigation"))}.getOrDefault(Navigation.AUTO),
            j.optInt("transparency",15).coerceIn(0,40),j.optInt("imageDim",70).coerceIn(55,90),
            j.optBoolean("compact",false),j.optBoolean("motion",true), j.optBoolean("monitor",true),
            j.optBoolean("skin",true),j.optBoolean("covers",true))
    }.getOrDefault(Options())
    @Synchronized fun save(c:Context,o:Options):Boolean=runCatching{
        val d=file(c);val out=d.startWrite()
        val j=JSONObject().put("accent",o.accent.name).put("backdrop",o.backdrop.name).put("navigation",o.navigation.name)
            .put("transparency",o.transparency.coerceIn(0,40)).put("imageDim",o.imageDim.coerceIn(55,90))
            .put("compact",o.compact).put("motion",o.motion).put("monitor",o.monitor).put("skin",o.skin).put("covers",o.covers)
        try{out.write(j.toString().toByteArray(Charsets.UTF_8));d.finishWrite(out)}catch(t:Throwable){d.failWrite(out);throw t}
        get(c)==o.copy(transparency=o.transparency.coerceIn(0,40),imageDim=o.imageDim.coerceIn(55,90))
    }.getOrDefault(false)
    fun add(ui:DesktopUi,parent:LinearLayout,isBusy:()->Boolean,recreate:()->Unit){
        val o=get(ui.context)
        fun change(next:Options){
            if(isBusy())android.widget.Toast.makeText(ui.context,ui.tr("Finish active tasks first.","Завершите активные задачи."),0).show()
            else if(save(ui.context,next))recreate()
            else android.widget.Toast.makeText(ui.context,ui.tr("Could not save appearance.","Не удалось сохранить дизайн."),0).show()
        }
        fun <T> picker(label:String,values:List<T>,current:T,name:(T)->String,apply:(T)->Options){
            val b=ui.button(name(current)+" ▾"){}.apply{contentDescription=label;minimumHeight=ui.dp(44)}
            ui.settingRow(parent,label,b,230)
            b.setOnClickListener{PrismMenu.show(b,label,values.map{v->PrismMenu.Item(name(v),selected=v==current){if(v!=current)change(apply(v))}},300)}
        }
        picker(ui.tr("Accent color","Акцентный цвет"),Accent.entries,o.accent,{when(it){
            Accent.BLUE->ui.tr("Ice blue","Ледяной синий");Accent.MINT->ui.tr("Mint","Мятный");Accent.LILAC->ui.tr("Lilac","Сиреневый");Accent.AMBER->ui.tr("Amber","Янтарный");Accent.SILVER->ui.tr("Silver","Серебристый")
        }},{o.copy(accent=it)})
        picker(ui.tr("Background tone","Тон фона"),Backdrop.entries,o.backdrop,{when(it){
            Backdrop.GRAPHITE->ui.tr("Graphite","Графит");Backdrop.BLACK->ui.tr("Black","Чёрный");Backdrop.SLATE->ui.tr("Slate","Сланец")
        }},{o.copy(backdrop=it)})
        picker(ui.tr("Sidebar","Боковая панель"),Navigation.entries,o.navigation,{when(it){
            Navigation.AUTO->ui.tr("Automatic","Автоматически");Navigation.ICONS->ui.tr("Icons","Только иконки");Navigation.FULL->ui.tr("Labels when space permits","Подписи, если есть место")
        }},{o.copy(navigation=it)})
        picker(ui.tr("Cover panel transparency","Прозрачность панелей"),listOf(0,10,15,20,30,40),o.transparency,{"$it%"},{o.copy(transparency=it)})
        picker(ui.tr("Image dimming","Затемнение фона"),listOf(55,60,70,80,90),o.imageDim,{"$it%"},{o.copy(imageDim=it)})
        fun toggle(label:String,checked:Boolean,apply:(Boolean)->Options){
            val c=android.widget.CheckBox(ui.context).apply{
                text=label;setTextColor(DesktopUi.TEXT);textSize=13f;minimumHeight=ui.dp(40);isChecked=checked
                setOnCheckedChangeListener{_,value->if(value!=checked)change(apply(value))}
            }
            parent.addView(c,LinearLayout.LayoutParams(-1,-2))
        }
        toggle(ui.tr("Compact instances","Компактные сборки"),o.compact){o.copy(compact=it)}
        toggle(ui.tr("Subtle transitions","Плавные переходы"),o.motion){o.copy(motion=it)}
        toggle(ui.tr("Device monitor","Мониторинг устройства"),o.monitor){o.copy(monitor=it)}
        toggle(ui.tr("3D skin preview","3D-превью скина"),o.skin){o.copy(skin=it)}
        toggle(ui.tr("Instance covers and last screenshots","Обложки и последние скриншоты"),o.covers){o.copy(covers=it)}
        ui.line(parent,ui.tr("Choose a local image in the home View menu. Cover transparency is applied over that background.","Локальное изображение можно выбрать в меню отображения на главной. Прозрачность панелей применяется поверх фона."))
        ui.addButton(parent,ui.tr("Reset Next appearance","Сбросить оформление Next")){change(Options())}
    }
}
