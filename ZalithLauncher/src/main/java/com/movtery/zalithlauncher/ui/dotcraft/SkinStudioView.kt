package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.feature.skins.*

/** Compact native editor: both canvases in landscape, tabs on narrow screens. */
class SkinStudioView(
    context:Context, val document:SkinDocument, val state:SkinEditState,
    private val actions:Actions, private val workspace:Boolean=false
):LinearLayout(context){
    interface Actions{
        fun createNew()
        fun importPng()
        fun library()
        fun save()
        fun export()
        fun account()
        fun help()
        fun close()
    }
    private val ui=DesktopUi(context)
    private fun tr(en:String,ru:String)=ui.tr(en,ru)
    private val brush=SkinBrush(document,state){refresh()}
    val pixels=SkinPixelView(context,document,state,brush){refresh()}
    val preview=SkinPreviewView(context,document,state,brush){refresh()}
    private val panels=ui.row()
    private val editPanel=ui.col()
    private val previewPanel=ui.col()
    private val buttons=ArrayList<Button>()
    private val fileButtons=ArrayList<Button>()
    private val swatchButtons=ArrayList<View>()
    private lateinit var modelButton:Button
    private lateinit var partButton:Button
    private lateinit var faceButton:Button
    private lateinit var layerButton:Button
    private lateinit var atlasButton:Button
    private lateinit var modeButton:Button
    private lateinit var paintButton:Button
    private lateinit var outerButton:Button
    private lateinit var mirrorButton:Button
    private lateinit var sizeButton:Button
    private lateinit var colorButton:Button
    private lateinit var undoButton:Button
    private lateinit var redoButton:Button
    private lateinit var status:TextView
    private lateinit var previewTitle:TextView
    private val toolButtons=linkedMapOf<SkinTool,Button>()
    private var wide=false
    private var novaDocked=false
    private lateinit var fileRow:LinearLayout
    private lateinit var toolRow:LinearLayout
    private lateinit var controlRow:LinearLayout
    private lateinit var resetViewButton:Button
    private val toolRail=ui.col()
    private val inspector=ui.col()
    private val inspectorScroll=ScrollView(context).apply{isVerticalScrollBarEnabled=true;addView(inspector,FrameLayout.LayoutParams(-1,-2))}
    private val partChoices=linkedMapOf<SkinPart,Button>()
    private val paletteRows=ArrayList<LinearLayout>()
    private lateinit var colorGroup:LinearLayout
    private lateinit var optionGroup:LinearLayout
    private lateinit var partGroup:LinearLayout
    private lateinit var paletteGroup:LinearLayout
    private var dockingInitialized=false
    private var showPreview=false
    private var busy=false
    private var initialized=false
    private val panelTitleColor=DesktopUi.MUTED
    private fun title(value:String)=ui.text(value,12,panelTitleColor,true).apply{setPadding(ui.dp(7),ui.dp(3),ui.dp(6),ui.dp(3))}
    private fun strip():LinearLayout {
        val row=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ui.dp(5),0,ui.dp(5),0)}
        val scroll=HorizontalScrollView(context).apply{isHorizontalScrollBarEnabled=false;isFillViewport=false;setBackgroundColor(ui.surface);addView(row,FrameLayout.LayoutParams(-2,-1))}
        addView(scroll,LayoutParams(-1,ui.dp(if(ui.compact)38 else 40)))
        return row
    }
    private fun button(row:LinearLayout,value:String,primary:Boolean=false,onClick:()->Unit):Button{
        val b=ui.button(value,primary,onClick).apply{
            maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(ui.dp(8),0,ui.dp(8),0);minimumWidth=ui.dp(45);contentDescription=value
        }
        row.addView(b,LayoutParams(-2,-1).apply{setMargins(ui.dp(2),ui.dp(2),ui.dp(2),ui.dp(2))});buttons+=b;return b
    }
    private fun label(b:Button,value:String,selected:Boolean=false){
        if(b.text.toString()==value&&b.isSelected==selected)return
        b.text=value;b.contentDescription=value;b.isSelected=selected
        b.background=if(selected)ui.tabBox(true)else ui.commandBox(false)
        b.setTextColor(if(selected)DesktopUi.TEXT else DesktopUi.MUTED)
    }
    private fun choose(title:String,items:List<String>,selected:Int,action:(Int)->Unit){
        if(busy)return
        PrismAlertDialog.Builder(context).setTitle(title).setSingleChoiceItems(items.toTypedArray(),selected){dialog,i->dialog.dismiss();action(i);refresh()}.setNegativeButton(android.R.string.cancel,null).show()
    }

    init{
        orientation=VERTICAL
        setBackgroundColor(if(ui.modern)ui.canvas else DesktopUi.WINDOW)
        val header=ui.row().apply{gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(ui.surface);setPadding(ui.dp(8),0,ui.dp(4),0)}
        header.addView(ImageView(context).apply{setImageResource(R.drawable.prism_mobile_mark);scaleType=ImageView.ScaleType.FIT_CENTER},LayoutParams(ui.dp(23),ui.dp(23)))
        header.addView(ui.text(tr("Skin Studio","Студия скинов"),15,DesktopUi.TEXT,true).apply{setPadding(ui.dp(8),0,0,0)},LayoutParams(0,-1,1f))
        val close=ui.button(tr("Close","Закрыть")){actions.close()};header.addView(close,LayoutParams(-2,ui.dp(34)));buttons+=close
        if(!workspace)addView(header,LayoutParams(-1,ui.dp(36)))
        val file=strip();fileRow=file
        val fileMenu=button(file,tr("File ▾","Файл ▾")){}
        fileMenu.setOnClickListener {
            if(!busy)PrismMenu.show(fileMenu,tr("File","Файл"),listOf(
                PrismMenu.Item(tr("New","Новый"),R.drawable.dc_prism_new){actions.createNew()},
                PrismMenu.Item(tr("Import PNG","Импорт PNG"),R.drawable.dc_prism_viewfolder){actions.importPng()},
                PrismMenu.Item(tr("My skins","Мои скины"),R.drawable.dc_prism_viewfolder){actions.library()},
                PrismMenu.Item(tr("Account skin","Скин аккаунта"),R.drawable.dc_prism_noaccount){actions.account()},
                PrismMenu.Item(tr("Help","Справка"),R.drawable.dc_prism_help,separator=true){actions.help()}
            ),280)
        }
        fileButtons+=fileMenu
        fileButtons+=button(file,tr("Save copy","Сохранить копию"),!ui.nova){actions.save()}
        fileButtons+=button(file,tr("Export PNG","Экспорт PNG"),ui.nova){actions.export()}
        if(ui.nova)fileButtons+=button(file,tr("Import PNG","Импорт PNG")){actions.importPng()}

        val selection=strip()
        modeButton=button(selection,"2D"){showPreview=!showPreview;layoutPanels(wide);refresh()}
        modelButton=button(selection,""){choose(tr("Arm model","Модель рук"),listOf(tr("Classic (4 px)","Классическая (4 px)"),tr("Slim (3 px)","Тонкая (3 px)")),state.model.ordinal){
            brush.end();state.model=SkinModel.entries[it]
        }}
        partButton=button(selection,""){choose(tr("Body part","Часть тела"),SkinPart.entries.map{partName(it)},state.part.ordinal){
            state.part=SkinPart.entries[it];state.atlas=false
        }}
        faceButton=button(selection,""){choose(tr("Face","Грань"),SkinFace.entries.map{faceName(it)},state.face.ordinal){
            state.face=SkinFace.entries[it];state.atlas=false
        }}
        layerButton=button(selection,""){state.layer=if(state.layer==SkinLayer.BASE)SkinLayer.OUTER else SkinLayer.BASE;if(state.layer==SkinLayer.OUTER)state.outerVisible=true;state.atlas=false;refresh()}
        atlasButton=button(selection,tr("Atlas","Развёртка")){state.atlas=!state.atlas;showPreview=false;layoutPanels(wide);refresh()}

        editPanel.setBackgroundColor(ui.canvas);previewPanel.setBackgroundColor(ui.canvas)
        editPanel.addView(title(tr("Pixel editor","Пиксельный редактор")),LayoutParams(-1,ui.dp(25)))
        editPanel.addView(pixels,LayoutParams(-1,0,1f))
        previewTitle=title(tr("3D preview · Rotate","3D-просмотр · Вращение"))
        previewPanel.addView(previewTitle,LayoutParams(-1,ui.dp(25)))
        previewPanel.addView(preview,LayoutParams(-1,0,1f))
        panels.addView(editPanel,LayoutParams(0,-1,1f))
        panels.addView(previewPanel,LayoutParams(0,-1,1f).apply{marginStart=ui.dp(3)})
        addView(panels,LayoutParams(-1,0,1f))

        val tools=strip();toolRow=tools
        for(t in SkinTool.entries)toolButtons[t]=button(tools,toolName(t)){state.tool=t;refresh()}
        undoButton=button(tools,tr("Undo","Отменить")){brush.end();document.undo();refresh()}
        redoButton=button(tools,tr("Redo","Повторить")){brush.end();document.redo();refresh()}
        sizeButton=button(tools,""){choose(tr("Brush size","Размер кисти"),(1..5).map{"$it × $it px"},state.size-1){state.size=it+1}}
        mirrorButton=button(tools,tr("Mirror","Зеркало")){state.mirror=!state.mirror;refresh()}
        val controls=strip();controlRow=controls
        colorButton=button(controls,""){showColors()}
        paintButton=button(controls,""){state.paint3D=!state.paint3D;if(state.paint3D)showPreview=true;layoutPanels(wide);refresh()}
        outerButton=button(controls,""){state.outerVisible=!state.outerVisible;if(!state.outerVisible)state.layer=SkinLayer.BASE;refresh()}
        resetViewButton=button(controls,tr("Reset view","Сброс вида")){state.yaw=25f;state.pitch=-10f;state.zoom=1f;refresh()}
        val colors=intArrayOf(0xff000000.toInt(),0xffffffff.toInt(),0xffafbbc0.toInt(),0xff5e6671.toInt(),0xffeac39a.toInt(),0xff894c34.toInt(),0xffdd4343.toInt(),0xffffac41.toInt(),0xffeacb4c.toInt(),0xff62bd64.toInt(),0xff21b8c2.toInt(),0xff367ce1.toInt(),0xff7959d6.toInt(),0xffd4699b.toInt())
        for(color in colors){
            val swatch=View(context).apply{background=ui.box(color,DesktopUi.EDGE,2);isClickable=true;isFocusable=true;contentDescription=hex(color);setOnClickListener{state.color=color;state.tool=SkinTool.BRUSH;refresh()}}
            controls.addView(swatch,LayoutParams(ui.dp(30),-1).apply{setMargins(ui.dp(2),ui.dp(3),ui.dp(2),ui.dp(3))});swatchButtons+=swatch
        }
        if(ui.nova){
            toolRail.setPadding(ui.dp(2),ui.dp(3),ui.dp(2),ui.dp(3));toolRail.background=ui.modernBox(DesktopUi.NOVA_SURFACE,10)
            inspector.setPadding(ui.dp(5),ui.dp(2),ui.dp(4),ui.dp(7))
            colorGroup=ui.group(inspector,tr("Color","Цвет"))
            paletteGroup=ui.col();colorGroup.addView(paletteGroup,LayoutParams(-1,-2))
            repeat((swatchButtons.size+3)/4){
                val row=ui.row();paletteRows.add(row);paletteGroup.addView(row,LayoutParams(-1,ui.dp(34)))
            }
            partGroup=ui.group(inspector,tr("Body part","Часть тела"))
            SkinPart.entries.forEach{part->
                val b=ui.button(partName(part)){brush.end();state.part=part;state.atlas=false;refresh()}.apply{
                    gravity=Gravity.START or Gravity.CENTER_VERTICAL;contentDescription=partName(part);minimumHeight=ui.dp(40)
                    setPadding(ui.dp(7),0,ui.dp(6),0)
                };partChoices[part]=b;partGroup.addView(b,LayoutParams(-1,ui.dp(40)))
            }
            optionGroup=ui.group(inspector,tr("Brush & preview","Кисть и просмотр"))
            dockingInitialized=true
        }
        status=ui.text("",11,DesktopUi.MUTED).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;setPadding(ui.dp(8),0,ui.dp(5),0)}
        addView(status,LayoutParams(-1,ui.dp(21)))
        initialized=true
        layoutPanels(false);refresh()
    }
    override fun onMeasure(wSpec:Int,hSpec:Int){
        if(initialized){
            val w=MeasureSpec.getSize(wSpec)/resources.displayMetrics.density
            val h=MeasureSpec.getSize(hSpec)/resources.displayMetrics.density
            val value=w>=560f&&w>=h*1.12f
            val dock=ui.nova&&value&&w>=645f
            if(value!=wide||dock!=novaDocked){wide=value;if(ui.nova)arrangeNova(dock);layoutPanels(wide);refresh()}
        }
        super.onMeasure(wSpec,hSpec)
    }
    private fun layoutPanels(both:Boolean){
        wide=both;modeButton.visibility=if(both)GONE else VISIBLE
        editPanel.visibility=if(both||!showPreview)VISIBLE else GONE
        previewPanel.visibility=if(both||showPreview)VISIBLE else GONE
        editPanel.layoutParams=LayoutParams(0,-1,if(novaDocked)1.25f else 1f)
        previewPanel.layoutParams=LayoutParams(0,-1,if(novaDocked).8f else 1f).apply{marginStart=if(both)ui.dp(7)else 0}
    }
    private fun detach(v:View){(v.parent as? android.view.ViewGroup)?.removeView(v)}
    private fun dockButton(v:Button,target:LinearLayout,height:Int=42){
        detach(v);target.addView(v,LayoutParams(-1,ui.dp(height)).apply{bottomMargin=ui.dp(3)})
    }
    private fun stripButton(v:View,target:LinearLayout,w:Int=-2){
        detach(v);target.addView(v,LayoutParams(if(w<0)-2 else ui.dp(w),-1).apply{setMargins(ui.dp(2),ui.dp(2),ui.dp(2),ui.dp(2))})
    }
    private fun arrangeNova(docked:Boolean){
        if(!dockingInitialized||novaDocked==docked)return
        novaDocked=docked
        fun stripVisibility(row:LinearLayout,show:Boolean){(row.parent as? View)?.visibility=if(show)VISIBLE else GONE}
        if(docked){
            panels.addView(toolRail,0,LayoutParams(ui.dp(48),-1).apply{marginEnd=ui.dp(6)})
            panels.addView(inspectorScroll,LayoutParams(ui.dp(176),-1).apply{marginStart=ui.dp(7)})
            toolButtons.values.forEach{dockButton(it,toolRail,44)}
            stripButton(undoButton,fileRow);stripButton(redoButton,fileRow)
            detach(colorButton);colorGroup.addView(colorButton,0,LayoutParams(-1,ui.dp(40)))
            swatchButtons.forEachIndexed{i,v->detach(v);paletteRows[i/4].addView(v,LayoutParams(0,-1,1f).apply{setMargins(ui.dp(2),ui.dp(3),ui.dp(2),ui.dp(3))})}
            listOf(sizeButton,mirrorButton,paintButton,outerButton,resetViewButton).forEach{dockButton(it,optionGroup)}
            partButton.visibility=GONE
            stripVisibility(toolRow,false);stripVisibility(controlRow,false)
        }else{
            detach(toolRail);detach(inspectorScroll)
            toolButtons.values.forEach{stripButton(it,toolRow)}
            listOf(undoButton,redoButton,sizeButton,mirrorButton).forEach{stripButton(it,toolRow)}
            listOf(colorButton,paintButton,outerButton,resetViewButton).forEach{stripButton(it,controlRow)}
            swatchButtons.forEach{stripButton(it,controlRow,30)}
            partButton.visibility=VISIBLE;stripVisibility(toolRow,true);stripVisibility(controlRow,true)
        }
    }
    private fun toolIcon(t:SkinTool):Int=when(t){
        SkinTool.BRUSH->R.drawable.nova_brush
        SkinTool.ERASER->R.drawable.nova_eraser
        SkinTool.FILL->R.drawable.nova_fill
        SkinTool.PICKER->R.drawable.nova_picker
    }
    private fun partName(p:SkinPart)=when(p){
        SkinPart.HEAD->tr("Head","Голова")
        SkinPart.BODY->tr("Body","Туловище")
        SkinPart.RIGHT_ARM->tr("Right arm","Правая рука")
        SkinPart.LEFT_ARM->tr("Left arm","Левая рука")
        SkinPart.RIGHT_LEG->tr("Right leg","Правая нога")
        SkinPart.LEFT_LEG->tr("Left leg","Левая нога")
    }
    private fun faceName(f:SkinFace)=when(f){
        SkinFace.FRONT->tr("Front","Спереди")
        SkinFace.BACK->tr("Back","Сзади")
        SkinFace.RIGHT->tr("Right","Справа")
        SkinFace.LEFT->tr("Left","Слева")
        SkinFace.TOP->tr("Top","Сверху")
        SkinFace.BOTTOM->tr("Bottom","Снизу")
    }
    private fun toolName(t:SkinTool)=when(t){
        SkinTool.BRUSH->tr("Brush","Кисть")
        SkinTool.ERASER->tr("Eraser","Ластик")
        SkinTool.FILL->tr("Fill","Заливка")
        SkinTool.PICKER->tr("Eyedropper","Пипетка")
    }
    private fun hex(color:Int)=if(Color.alpha(color)==255)String.format(java.util.Locale.ROOT,"#%06X",color and 0xffffff)else String.format(java.util.Locale.ROOT,"#%08X",color)
    private fun showColors(){
        val field=ui.edit("#RRGGBB / #AARRGGBB",hex(state.color))
        val root=ui.col().apply{setPadding(ui.dp(12),ui.dp(8),ui.dp(12),ui.dp(8));addView(ui.text(tr("Custom color (hex)","Свой цвет (HEX)"),13));addView(field,LayoutParams(-1,-2))}
        val dialog=PrismAlertDialog.Builder(context).setTitle(tr("Brush color","Цвет кисти")).setView(root).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).create()
        dialog.setOnShowListener{dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val str=field.text.toString().trim().let{if(it.startsWith("#"))it else "#$it"}
            if(!str.matches(Regex("#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})"))){field.error=tr("Enter 6 or 8 hex digits","Введите 6 или 8 цифр HEX");return@setOnClickListener}
            state.color=Color.parseColor(str);state.tool=SkinTool.BRUSH;dialog.dismiss();refresh()
        }}
        dialog.show()
    }
    fun setBusy(value:Boolean){busy=value;refresh()}
    fun refresh(){
        if(!initialized)return
        label(modeButton,if(showPreview)"3D" else "2D",true)
        label(modelButton,if(state.model==SkinModel.CLASSIC)tr("Classic","Классика")else tr("Slim","Тонкие руки"))
        label(partButton,partName(state.part))
        label(faceButton,faceName(state.face))
        label(layerButton,if(state.layer==SkinLayer.BASE)tr("Base layer","Основа")else tr("Outer layer","Внешний слой"),state.layer==SkinLayer.OUTER)
        label(atlasButton,tr("Atlas","Развёртка"),state.atlas)
        toolButtons.forEach{(tool,b)->
            if(novaDocked){
                if(b.text.isNotEmpty()||b.isSelected!=(state.tool==tool)){
                    b.isSelected=state.tool==tool;b.background=ui.flatRow(b.isSelected);b.text=""
                }
                b.contentDescription=toolName(tool);b.tooltipText=toolName(tool)
                b.setCompoundDrawablesWithIntrinsicBounds(0,toolIcon(tool),0,0)
                b.gravity=Gravity.CENTER;b.setPadding(0,ui.dp(8),0,0)
            }else{
                label(b,toolName(tool),state.tool==tool)
                b.setCompoundDrawablesWithIntrinsicBounds(0,0,0,0);b.setPadding(ui.dp(8),0,ui.dp(8),0)
            }
        }
        partChoices.forEach{(part,b)->if(b.isSelected!=(state.part==part)){b.isSelected=state.part==part;b.background=ui.flatRow(b.isSelected)};b.gravity=Gravity.START or Gravity.CENTER_VERTICAL;b.isEnabled=!busy}
        label(sizeButton,"${state.size} px")
        label(mirrorButton,tr("Mirror","Зеркало"),state.mirror)
        if(colorButton.text.toString()!=hex(state.color)){
            colorButton.text=hex(state.color);colorButton.contentDescription=tr("Custom color ","Свой цвет ")+hex(state.color)
            colorButton.background=ui.box(state.color,DesktopUi.EDGE,3);colorButton.setTextColor(if(Color.red(state.color)*.299+Color.green(state.color)*.587+Color.blue(state.color)*.114>140)Color.BLACK else Color.WHITE)
        }
        previewTitle.text=if(state.paint3D)tr("3D preview · Paint","3D-просмотр · Рисование")else tr("3D preview · Rotate","3D-просмотр · Вращение")
        label(paintButton,if(state.paint3D)tr("3D: Paint","3D: Рисование")else tr("3D: Orbit","3D: Вращение"),state.paint3D)
        label(outerButton,tr("Outer visible","Внешний слой виден"),state.outerVisible)
        buttons.forEach{it.isEnabled=!busy};swatchButtons.forEach{it.isEnabled=!busy}
        undoButton.isEnabled=!busy&&document.canUndo;redoButton.isEnabled=!busy&&document.canRedo
        pixels.isEnabled=!busy;preview.isEnabled=!busy
        val r=SkinLayout.rect(state.id(),state.model)
        status.text=if(busy)tr("Working…","Выполняется…")else "64 × 64  •  "+partName(state.part)+" / "+faceName(state.face)+"  •  ${r.width} × ${r.height} px  •  "+hex(state.color)
        pixels.invalidate();preview.invalidate()
    }
    fun finishStroke(){brush.end()}
}
