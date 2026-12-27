package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import net.kdt.pojavlaunch.Tools
import net.kdt.pojavlaunch.customcontrols.CustomControls
import net.kdt.pojavlaunch.customcontrols.LayoutConverter
import com.movtery.zalithlauncher.ui.subassembly.customcontrols.ControlInfoData
import net.objecthunter.exp4j.ExpressionBuilder
import net.objecthunter.exp4j.function.Function
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.FileAlreadyExistsException

/** Editable touch layouts in the same JSON format consumed by ControlLayout.
 * Imported files are parsed and bounded before publishing, never overwrite a local layout. */
object PrismControlLayouts {
    const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_CONTROLS = 256
    private const val MAX_FORMULA = 2048

    enum class Preset(val id:String,val en:String,val ru:String,val detailsEn:String,val detailsRu:String) {
        CLASSIC("classic","Classic","Классика","The familiar original layout; all usual keys, including diagonal movement.","Оригинальная раскладка со всеми привычными кнопками, включая диагонали."),
        PVP("pvp","PvP","PvP","Large attack and jump targets; sprint, sneak, swap hand, quick slots 1–3 and slot cycling.","Крупные кнопки атаки и прыжка, бег, приседание, смена руки, слоты 1–3 и прокрутка."),
        SURVIVAL("survival","Survival","Выживание","Movement, building, inventory, offhand, camera and quick tools for survival play.","Передвижение, строительство, инвентарь, смена руки, камера и быстрые инструменты для выживания."),
        MINIMAL("minimal","Minimal","Минималистичная","Essential movement, interaction, inventory, chat and pause with more space for the game.","Основные движения, взаимодействие, инвентарь, чат и пауза. Больше места для игры."),
        GAMEPAD("gamepad","Physical controller","Физический геймпад","Clear the game view, keep touch pause, keyboard and mouse toggle; connect a controller for gameplay.","Свободный экран, сохранены пауза, клавиатура и переключение мыши. Для игры нужен подключённый геймпад.")
    }

    private fun local(context:Context,en:String,ru:String)=if(context.resources.configuration.locales[0].language=="ru")ru else en

    fun name(context:Context,preset:Preset)=local(context,preset.en,preset.ru)
    fun description(context:Context,preset:Preset)=local(context,preset.detailsEn,preset.detailsRu)

    /** Read no more than the maximum, including for content providers with an unknown size. */
    fun readBounded(stream:InputStream):ByteArray {
        val out=ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val n=stream.read(buffer)
            if(n<0)break
            if(n==0)continue
            require(out.size()+n<=MAX_BYTES){"Control layout exceeds 2 MiB"}
            out.write(buffer,0,n)
        }
        return out.toByteArray()
    }

    /** Reject deeply nested and unbalanced JSON before invoking Android/Gson parsers. */
    private fun decode(bytes:ByteArray):String {
        require(bytes.isNotEmpty() && bytes.size<=MAX_BYTES){"Invalid layout size"}
        val text=StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        var quote=false;var escape=false;var depth=0
        for(c in text){
            if(quote){
                if(escape)escape=false else if(c=='\\')escape=true else if(c=='"')quote=false
            }else when(c){
                '"'->quote=true
                '{','['->{depth++;require(depth<=64){"Layout JSON is too deeply nested"}}
                '}',']'->{depth--;require(depth>=0){"Invalid JSON"}}
            }
        }
        require(depth==0 && !quote){"Invalid JSON"}
        return text
    }

    private val variable=Regex("\\$\\{([a-z_]+)\\}")
    private val values=listOf(
        mapOf("top" to 0,"left" to 0,"right" to 912,"bottom" to 387,"width" to 48,"height" to 48,"screen_width" to 960,"screen_height" to 435,"margin" to 4,"preferred_scale" to 100),
        mapOf("top" to 0,"left" to 0,"right" to 312,"bottom" to 672,"width" to 48,"height" to 48,"screen_width" to 360,"screen_height" to 720,"margin" to 4,"preferred_scale" to 100)
    )

    private fun formula(value:String) {
        require(value.isNotBlank() && value.length<=MAX_FORMULA){"Invalid position formula"}
        values.forEach { vars ->
            val converted=variable.replace(value){m->(vars[m.groupValues[1]] ?: error("Unknown layout variable")).toString()}
            // The input engine supports mathematical expressions and the px/dp conversion functions.
            val result=ExpressionBuilder(converted)
                .function(object:Function("px",1){override fun apply(vararg args:Double)=args[0]})
                .function(object:Function("dp",1){override fun apply(vararg args:Double)=args[0]})
                .build().evaluate()
            require(result.isFinite() && kotlin.math.abs(result)<1e7){"Invalid position formula"}
        }
    }

    private fun validateButton(button:JSONObject){
        require(button.getString("name").length<=128){"Button name too long"}
        for(key in arrayOf("width","height")){
            val n=button.getDouble(key);require(n.isFinite() && n>0 && n<=2048){"Invalid button size"}
        }
        formula(button.getString("dynamicX"));formula(button.getString("dynamicY"))
        val codes=button.getJSONArray("keycodes")
        require(codes.length()==4){"Invalid key bindings"}
        for(i in 0 until codes.length()) {
            val n=codes.getDouble(i)
            require(n.isFinite() && n==n.toInt().toDouble() && n in -9.0..348.0){"Unknown key binding"}
        }
        val opacity=button.getDouble("opacity")
        require(opacity.isFinite() && opacity in 0.0..1.0){"Invalid opacity"}
        val radii=button.optDouble("cornerRadius",0.0);val stroke=button.optDouble("strokeWidth",0.0)
        require(radii.isFinite() && radii in 0.0..100.0 && stroke.isFinite() && stroke in 0.0..2048.0){"Invalid button style"}
    }

    private fun validateV8(obj:JSONObject){
        val scale=obj.getDouble("scaledAt")
        require(scale.isFinite() && scale>0 && scale<=1000){"Invalid layout scale"}
        val buttons=obj.getJSONArray("mControlDataList")
        val joysticks=obj.getJSONArray("mJoystickDataList")
        val drawers=obj.getJSONArray("mDrawerDataList")
        var count=buttons.length()+joysticks.length()+drawers.length()
        require(count<=MAX_CONTROLS){"Too many controls"}
        for(i in 0 until buttons.length())validateButton(buttons.getJSONObject(i))
        for(i in 0 until joysticks.length())validateButton(joysticks.getJSONObject(i))
        for(i in 0 until drawers.length()){
            val drawer=drawers.getJSONObject(i)
            require(drawer.getString("orientation") in setOf("DOWN","UP","LEFT","RIGHT","FREE")){"Invalid drawer orientation"}
            validateButton(drawer.getJSONObject("properties"))
            val sub=drawer.getJSONArray("buttonProperties")
            count+=sub.length();require(count<=MAX_CONTROLS){"Too many controls"}
            for(j in 0 until sub.length())validateButton(sub.getJSONObject(j))
        }
        val info=obj.getJSONObject("mControlInfoDataList")
        listOf("name","author","version","desc").forEach { require(info.getString(it).length<=8192){"Layout information too long"} }
    }

    /** Converts older supported schemas with the actual launcher converter, then checks every control.
     * The converter receives no filename, so it cannot change the imported provider's file. */
    fun normalize(context:Context,bytes:ByteArray):ByteArray {
        val text=decode(bytes)
        val root=JSONObject(text)
        val version=if(root.has("version"))root.getInt("version") else 1
        require(version in 1..8){"Unsupported layout version"}
        require(root.has("mControlDataList") || root.has("mJoystickDataList") || root.has("mDrawerDataList")){"Not a touch layout"}
        val layout=if(version==8) Tools.GLOBAL_GSON.fromJson(text,CustomControls::class.java)
            else LayoutConverter.loadFromJsonObject(context,root,text,null,false)
        requireNotNull(layout){"Unreadable layout"}
        val normalized=if(layout.version in 6..7)LayoutConverter.convertV6_7Layout(JSONObject(Tools.GLOBAL_GSON.toJson(layout)))else layout
        // All supported runtime schemas are now written as v8, not as an unsafe original.
        normalized.version=8
        if(normalized.mControlInfoDataList==null)normalized.mControlInfoDataList=ControlInfoData()
        normalized.mControlInfoDataList.fileName=null
        val obj=JSONObject(Tools.GLOBAL_GSON.toJson(normalized))
        validateV8(obj)
        return obj.toString(2).toByteArray(StandardCharsets.UTF_8).also{require(it.size<=MAX_BYTES)}
    }

    private fun cleanName(input:String):String {
        val base=input.replace(Regex("(?i)\\.json$"),"").trim()
            .replace(Regex("[^\\p{L}\\p{N} _.-]"),"_").take(100).trim(' ','.')
        return base.ifBlank{"imported-layout"}
    }

    @Synchronized fun saveNew(dir:File,suggestedName:String,bytes:ByteArray):File {
        require(dir.isDirectory || dir.mkdirs()){"Control directory unavailable"}
        val canonicalDir=dir.canonicalFile
        val base=cleanName(suggestedName)
        val temp=File.createTempFile(".incoming-layout-", ".part", canonicalDir)
        try{
            temp.writeBytes(bytes)
            for(i in 1..10000){
                val name=if(i==1)"$base.json" else "$base-$i.json"
                val target=File(canonicalDir,name)
                if(target.exists() || Files.isSymbolicLink(target.toPath()))continue
                try { Files.move(temp.toPath(),target.toPath());return target }
                catch(_:FileAlreadyExistsException){continue}
            }
            error("Too many duplicate layout names")
        }finally{temp.delete()}
    }

    fun importFile(context:Context,dir:File,name:String,stream:InputStream):File =
        saveNew(dir,name,normalize(context,readBounded(stream)))

    /** Export an exact local editable JSON file; do not follow a symlink outside of the control directory. */
    fun exportBytes(dir:File,file:File):ByteArray {
        require(file.isFile && !Files.isSymbolicLink(file.toPath()) &&
            file.canonicalFile.parentFile==dir.canonicalFile){"Invalid control file"}
        require(file.name.endsWith(".json",true)){"Invalid control file"}
        return file.inputStream().use(::readBounded)
    }

    fun createPreset(context:Context,dir:File,preset:Preset):File{
        val obj=if(preset==Preset.CLASSIC)context.assets.open("default.json").use{JSONObject(decode(readBounded(it)))}
            else createTouchPreset(preset)
        obj.put("mControlInfoDataList",JSONObject()
            .put("name","Prism · "+name(context,preset)).put("author","Prism Mobile")
            .put("version","1").put("desc",description(context,preset)))
        return saveNew(dir,"Prism-"+preset.id,normalize(context,obj.toString().toByteArray(StandardCharsets.UTF_8)))
    }

    private fun createTouchPreset(preset:Preset):JSONObject{
        val buttons=JSONArray()
        fun btn(name:String,key:Int,x:String,y:String,w:Int,h:Int,menu:Boolean=true,accent:Boolean=false){
            buttons.put(JSONObject()
                .put("name",name).put("keycodes",JSONArray(listOf(key,0,0,0)))
                .put("dynamicX",x).put("dynamicY",y).put("width",w).put("height",h)
                .put("opacity",1.0).put("bgColor",if(accent)0x88405c76.toInt()else 0x66000000)
                .put("strokeColor",0x9996a3ab.toInt()).put("strokeWidth",1.0).put("cornerRadius",18.0)
                .put("displayInGame",true).put("displayInMenu",menu)
                .put("isToggle",false).put("isSwipeable",false).put("passThruEnabled",false))
        }
        val m="\${margin}";val w="\${width}";val h="\${height}";val right="\${right}";val bottom="\${bottom}"
        fun left(i:Int)="$m + $i * ($w + $m)"
        fun fromRight(i:Int)="$right - $m - $i * ($w + $m)"
        fun fromBottom(i:Int)="$bottom - $m - $i * ($h + $m)"
        btn("ESC",256,left(0),m,48,30)
        btn("Input",-1,left(1),m,48,30)
        btn("Mouse",-5,fromRight(0),m,48,30)
        // Touch fallback doesn't hide GUI itself, and the launcher floating menu remains available.
        if(preset!=Preset.GAMEPAD){
            btn("GUI",-2,fromRight(1),m,48,30)
            btn("T",84,left(2),m,48,30)
            val movement=42
            btn("▲",87,left(1),fromBottom(1),movement,movement,false)
            btn("◀",65,left(0),fromBottom(0),movement,movement,false)
            btn("▼",83,left(1),fromBottom(0),movement,movement,false)
            btn("▶",68,left(2),fromBottom(0),movement,movement,false)
            val attack=if(preset==Preset.PVP)56 else 48
            btn("ATK",-3,fromRight(1),fromBottom(1),attack,attack,true,true)
            btn("USE",-4,fromRight(0),fromBottom(1),attack,attack,true,true)
            btn("JUMP",32,fromRight(0),fromBottom(0),attack,attack,false,true)
            btn("SHIFT",340,fromRight(1),fromBottom(0),attack,attack,false)
            btn("E",69,fromRight(0),"$m + px(42) / 100 * \${preferred_scale}",48,36,true)
            if(preset==Preset.SURVIVAL){
                // Explicit normal Minecraft keys. Keep centre clear for camera/aiming.
                btn("RUN",341,left(0),fromBottom(2),42,42,false)
                btn("F",70,left(2),fromBottom(2),42,42,false)
                btn("F5",294,left(0),"$m + px(42) / 100 * \${preferred_scale}",42,36,false)
                btn("◁",-7,fromRight(2),fromBottom(1),attack,attack,false)
                btn("▷",-8,fromRight(2),fromBottom(0),attack,attack,false)
            }
            if(preset==Preset.PVP){
                btn("RUN",341,left(0),fromBottom(2),42,42,false)
                btn("F",70,left(2),fromBottom(2),42,42,false)
                // Keep quick hotbar controls near the upper-left (not over the central aiming area).
                btn("1",49,left(0),"$m + px(42) / 100 * \${preferred_scale}",42,36,false)
                btn("2",50,left(1),"$m + px(42) / 100 * \${preferred_scale}",42,36,false)
                btn("3",51,left(2),"$m + px(42) / 100 * \${preferred_scale}",42,36,false)
                btn("◁",-7,fromRight(2),fromBottom(1),attack,attack,false)
                btn("▷",-8,fromRight(2),fromBottom(0),attack,attack,false)
            }
        }
        return JSONObject().put("version",8).put("scaledAt",100).put("mControlDataList",buttons)
            .put("mDrawerDataList",JSONArray()).put("mJoystickDataList",JSONArray())
            .put("mControlInfoDataList",JSONObject().put("name","Prism").put("author","Prism Mobile").put("version","1").put("desc",""))
    }
}
