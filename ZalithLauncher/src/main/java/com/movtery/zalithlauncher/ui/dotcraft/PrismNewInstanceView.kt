package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.movtery.zalithlauncher.R

/** New-instance window: shared by real selector and visual test, backed by supplied version rows. */
class PrismNewInstanceView(context:Context,private val callbacks:Callbacks,groups:List<String>):LinearLayout(context){
    interface Callbacks{fun filter(type:String);fun refresh();fun select(index:Int);fun next(name:String,group:String,loader:String);fun cancel();fun modpacks();fun curseforge(){modpacks()};fun help();fun importPack(){modpacks()}}
    val ui=DesktopUi(context)
    val window=PrismWindow(context,ui.tr("New Instance — Prism Mobile","Новая сборка — Prism Mobile"),true,false){callbacks.cancel()}
    val table=PrismTable(context,listOf(ui.tr("Version","Версия"),ui.tr("Released","Дата"),ui.tr("Type","Тип")),listOf(6.6f,2.1f,1.45f)){callbacks.select(it)}
    val name=ui.edit("")
    private var group=""
    private var loader="None"
    private val groupField=ui.button(ui.tr("No group","Без группы")){ }
    private lateinit var loaderGuide:TextView
    private lateinit var loaderTitle:TextView
    private lateinit var loaderIcon:ImageView
    private val main=ui.col().apply{setPadding(0,0,0,ui.dp(15))}
    private val versionArea=FrameLayout(context)
    private val versionEmpty=ui.emptyState(ui.tr("No versions available. Refresh to try again.","Версии пока недоступны. Нажмите «Обновить»."))
    private var manualName=false
    private var updatingName=false
    private var shortLayout=false
    private lateinit var topIcon:ImageView
    private lateinit var topNameRow:LinearLayout
    private lateinit var topGroupRow:LinearLayout
    private lateinit var topBar:LinearLayout
    private lateinit var topFields:LinearLayout
    private var modernWide=false
    private lateinit var loaderPanel:LinearLayout
    private lateinit var loaderSpacing:View
    private lateinit var loaderRule:View
    private lateinit var compactLoader:Button
    private lateinit var loaderRadios:RadioGroup
    private val loaderKeys=listOf("None","NeoForge","Forge","Fabric","Quilt","OptiFine")
    private fun loaderLabel(key:String)=if(key=="None")ui.tr("None","Нет")else key
    init {
        orientation=VERTICAL;addView(window,LayoutParams(-1,-1));window.footerPaddingRight=12;window.navRatio=if(ui.modern).18f else .132f;window.inset(6,6,10,8,if(ui.modern)38 else 44)
        val top=window.toolbar();top.gravity=Gravity.CENTER_VERTICAL;top.setPadding(ui.dp(10),ui.dp(5),ui.dp(10),ui.dp(5));if(!ui.modern)window.toolbarRule()
        val icon=ImageView(context).apply{setImageResource(R.drawable.dc_instance_grass);scaleType=ImageView.ScaleType.FIT_CENTER;background=if(ui.modern)ui.modernBox(DesktopUi.MODERN_ELEVATED,10)else ui.box(DesktopUi.HEADER,DesktopUi.EDGE);setPadding(ui.dp(5),ui.dp(5),ui.dp(5),ui.dp(5))}
        topBar=top;topIcon=icon
        top.addView(icon,LayoutParams(ui.dp(if(ui.compact)66 else 54),ui.dp(if(ui.compact)66 else 54)).apply{rightMargin=ui.dp(8)})
        val fields=ui.col();topFields=fields;top.addView(fields,LayoutParams(0,-2,1f))
        val r=ui.row().apply{gravity=Gravity.CENTER_VERTICAL};r.addView(ui.text(ui.tr("Name:","Имя:")),LayoutParams(ui.dp(64),ui.dp(30)));r.addView(name,LayoutParams(0,ui.dp(34),1f));fields.addView(r,LayoutParams(-1,ui.dp(38)));topNameRow=r
        val g=ui.row().apply{gravity=Gravity.CENTER_VERTICAL};g.addView(ui.text(ui.tr("Group:","Группа:")),LayoutParams(ui.dp(64),ui.dp(30)));g.addView(groupField,LayoutParams(0,ui.dp(34),1f));g.addView(ui.text("▾",13).apply{gravity=Gravity.CENTER;setBackgroundColor(DesktopUi.HEADER);setOnClickListener{groupField.performClick()}},LayoutParams(ui.dp(26),ui.dp(34)));fields.addView(g,LayoutParams(-1,ui.dp(38)));topGroupRow=g;groupField.setOnClickListener{val options=listOf(ui.tr("No group","Без группы"))+groups;PrismMenu.show(groupField,ui.tr("Group","Группа"),options.mapIndexed{i,option->PrismMenu.Item(option,R.drawable.dc_prism_tag,selected=groups.getOrNull(i-1).orEmpty()==group){group=groups.getOrNull(i-1).orEmpty();groupField.text=option+if(ui.modern)" ▾"else ""}},300)}
        if(ui.modern){name.hint=ui.tr("Instance name","Имя сборки");name.contentDescription=ui.tr("Instance name","Имя сборки");groupField.text=ui.tr("No group ▾","Без группы ▾");groupField.contentDescription=ui.tr("Group","Группа");g.getChildAt(2).visibility=GONE}
        name.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){if(!updatingName)manualName=true};override fun afterTextChanged(s:android.text.Editable?){}})
        window.nav(ui.tr("Custom","Своя сборка"),R.drawable.dc_prism_minecraft,true){}
        window.nav(ui.tr("Import","Импорт"),R.drawable.dc_prism_viewfolder,false){callbacks.importPack()}
        window.nav("CurseForge",R.drawable.dc_provider_curseforge,false){callbacks.curseforge()}
        window.nav("Modrinth",R.drawable.dc_provider_modrinth,false){callbacks.modpacks()}
        window.heading(ui.tr("Custom","Своя сборка"),R.drawable.dc_prism_minecraft)
        val upper=ui.row();main.addView(upper,LayoutParams(-1,0,1.22f))
        table.searchOnly();table.headerHeight(23);table.rowHeight=if(ui.modern)44 else 30;table.rowIconSpace=22;versionArea.addView(table,FrameLayout.LayoutParams(-1,-1))
        if(ui.modern){
            table.emptyMessage=ui.tr("No versions available. Refresh to try again.","Версии пока недоступны. Нажмите «Обновить».");table.emptyIcon=R.drawable.dc_prism_minecraft
            val types=listOf("release" to ui.tr("Releases","Релизы"),"snapshot" to ui.tr("Snapshots","Снапшоты"),"old_beta" to ui.tr("Betas","Беты"),"old_alpha" to ui.tr("Alphas","Альфы"))
            var selectedType="release"
            val strip=ui.row().apply{gravity=Gravity.END or Gravity.CENTER_VERTICAL}
            val type=ui.button(types.first().second+" ▾"){}.apply{contentDescription=ui.tr("Version type","Тип версий")}
            type.setOnClickListener{PrismMenu.show(type,ui.tr("Version type","Тип версий"),types.map{(id,label)->PrismMenu.Item(label,selected=id==selectedType){selectedType=id;type.text="$label ▾";callbacks.filter(id)}},260)}
            strip.addView(type,LayoutParams(-2,ui.dp(40)).apply{marginEnd=ui.dp(4)})
            strip.addView(ui.button(ui.tr("Refresh","Обновить")){callbacks.refresh()},LayoutParams(-2,ui.dp(40)))
            table.setSearchTrailing(strip)
        }else{
            versionArea.addView(versionEmpty,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));versionEmpty.translationY=-ui.dp(4).toFloat();versionEmpty.translationX=ui.dp(4).toFloat()
        }
        upper.addView(versionArea,LayoutParams(0,-1,1f))
        val filter=ui.col().apply{setPadding(ui.dp(7),0,0,0)};if(!ui.modern)upper.addView(filter,LayoutParams(ui.dp(115),-1));filter.addView(ui.text(ui.tr("Filter","Фильтр")).apply{gravity=Gravity.CENTER},LayoutParams(-1,ui.dp(22)))
        val types=ui.col();val typeChecks=mutableListOf<CheckBox>();listOf("release" to ui.tr("Releases","Релизы"),"snapshot" to ui.tr("Snapshots","Снапшоты"),"old_beta" to ui.tr("Betas","Беты"),"old_alpha" to ui.tr("Alphas","Альфы")).forEachIndexed{i,p->val cb=CheckBox(context).apply{text=p.second;textSize=13f;setTextColor(DesktopUi.TEXT);buttonDrawable=context.getDrawable(R.drawable.dc_qt_check);buttonTintList=null;setPadding(ui.dp(2),0,0,0);compoundDrawablePadding=ui.dp(8);isChecked=i==0};typeChecks.add(cb);types.addView(cb,LayoutParams(-1,ui.dp(if(ui.compact)32 else 38)));cb.setOnClickListener{typeChecks.forEach{it.isChecked=it===cb};callbacks.filter(p.first)}};types.addView(CheckBox(context).apply{text=ui.tr("Experiments","Эксперименты");textSize=13f;setTextColor(DesktopUi.MUTED);buttonDrawable=context.getDrawable(R.drawable.dc_qt_check);buttonTintList=null;compoundDrawablePadding=ui.dp(5);isEnabled=false},LayoutParams(-1,ui.dp(30)));filter.addView(ScrollView(context).apply{isFillViewport=false;addView(types,FrameLayout.LayoutParams(-1,-2))},LayoutParams(-1,0,1f));filter.addView(ui.button(ui.tr("Refresh","Обновить")){callbacks.refresh()}.apply{gravity=Gravity.CENTER},LayoutParams(-1,ui.dp(36)))
        loaderSpacing=View(context);main.addView(loaderSpacing,LayoutParams(-1,ui.dp(9)));ui.rule(main);loaderRule=main.getChildAt(main.childCount-1)
        val lower=ui.row();loaderPanel=lower;main.addView(lower,LayoutParams(-1,0,.78f));val empty=FrameLayout(context).apply{background=ui.box(DesktopUi.TABLE,DesktopUi.EDGE)}
        val loaderInfo=ui.col().apply{gravity=Gravity.CENTER;setPadding(ui.dp(10),ui.dp(10),ui.dp(10),ui.dp(10))}
        loaderIcon=ImageView(context).apply{scaleType=ImageView.ScaleType.FIT_CENTER}
        loaderInfo.addView(loaderIcon,LayoutParams(ui.dp(40),ui.dp(40)))
        loaderTitle=ui.text("",16,DesktopUi.TEXT,true).apply{gravity=Gravity.CENTER}
        loaderInfo.addView(loaderTitle,LayoutParams(-1,-2).apply{topMargin=ui.dp(6)})
        loaderGuide=ui.emptyState("")
        loaderInfo.addView(loaderGuide,LayoutParams(-1,-2))
        empty.addView(ScrollView(context).apply{isFillViewport=true;addView(loaderInfo,FrameLayout.LayoutParams(-1,-2))},FrameLayout.LayoutParams(-1,-1))
        val loaderCol=ui.col();loaderCol.addView(empty,LayoutParams(-1,0,1f));lower.addView(loaderCol,LayoutParams(0,-1,1f))
        refreshLoaderGuide()
        val loaders=ui.col().apply{setPadding(ui.dp(6),0,0,0)};lower.addView(loaders,LayoutParams(ui.dp(100),-1));loaders.addView(ui.text(ui.tr("Mod Loader","Загрузчик")).apply{gravity=Gravity.CENTER},LayoutParams(-1,ui.dp(22)))
        val radios=RadioGroup(context);loaderRadios=radios;loaderKeys.forEachIndexed{i,key->radios.addView(RadioButton(context).apply{id=View.generateViewId();text=loaderLabel(key);textSize=13f;setTextColor(DesktopUi.TEXT);buttonDrawable=context.getDrawable(R.drawable.dc_qt_radio);buttonTintList=null;setPadding(ui.dp(2),0,0,0);compoundDrawablePadding=ui.dp(8);isChecked=i==0;setOnClickListener{loader=key;refreshLoaderGuide();updateCompactLoader()}},RadioGroup.LayoutParams(-1,ui.dp(if(ui.compact)32 else 38)))};loaders.addView(ScrollView(context).apply{isFillViewport=false;addView(radios,FrameLayout.LayoutParams(-1,-2))},LayoutParams(-1,0,1f));loaders.addView(ui.button(ui.tr("Refresh","Обновить")){callbacks.refresh()}.apply{gravity=Gravity.CENTER},LayoutParams(-1,ui.dp(36)))
        compactLoader=ui.button(""){}.apply{
            setOnClickListener{
                PrismMenu.show(this,ui.tr("Mod Loader","Загрузчик"),loaderKeys.mapIndexed{i,k->
                    PrismMenu.Item(loaderLabel(k),selected=loader==k){
                        loader=k;loaderRadios.check(loaderRadios.getChildAt(i).id);refreshLoaderGuide();updateCompactLoader()
                    }
                },250)
            }
        }
        updateCompactLoader()
        if(ui.modern){
            fields.addView(compactLoader,LayoutParams(-1,ui.dp(40)).apply{topMargin=ui.dp(3)})
            loaderPanel.visibility=GONE;loaderSpacing.visibility=GONE;loaderRule.visibility=GONE
            main.setPadding(0,0,0,ui.dp(4))
            compactLoader.visibility=VISIBLE
        }else{
            main.addView(compactLoader,LayoutParams(-1,ui.dp(34)).apply{topMargin=ui.dp(3)})
            compactLoader.visibility=GONE
        }
        window.useView(main);window.bottom({callbacks.help()},listOf("OK" to {callbacks.next(name.text.toString(),group,loader)},ui.tr("Cancel","Отмена") to {callbacks.cancel()}))
    }
    private fun updateCompactLoader(){
        if(::compactLoader.isInitialized)compactLoader.text=ui.tr("Mod Loader: ","Загрузчик: ")+loaderLabel(loader)+" ▾"
    }
    override fun onMeasure(wSpec:Int,hSpec:Int){
        val short=View.MeasureSpec.getMode(hSpec)!=View.MeasureSpec.UNSPECIFIED && View.MeasureSpec.getSize(hSpec)<ui.dp(420)
        if(ui.modern){
            val wide=View.MeasureSpec.getMode(wSpec)!=View.MeasureSpec.UNSPECIFIED&&View.MeasureSpec.getSize(wSpec)>=ui.dp(560)
            if(wide!=modernWide||short!=shortLayout){
                modernWide=wide;shortLayout=short
                topFields.orientation=if(wide)HORIZONTAL else VERTICAL
                topFields.gravity=Gravity.CENTER_VERTICAL
                val fieldHeight=ui.dp(if(short)36 else 40)
                topNameRow.getChildAt(0).visibility=if(wide)GONE else VISIBLE
                topGroupRow.getChildAt(0).visibility=if(wide)GONE else VISIBLE
                topNameRow.layoutParams=if(wide)LayoutParams(0,fieldHeight,1.3f).apply{marginEnd=ui.dp(5)}else LayoutParams(-1,fieldHeight)
                topGroupRow.layoutParams=if(wide)LayoutParams(0,fieldHeight,1f).apply{marginEnd=ui.dp(5)}else LayoutParams(-1,fieldHeight).apply{topMargin=ui.dp(3)}
                compactLoader.layoutParams=if(wide)LayoutParams(-2,fieldHeight)else LayoutParams(-1,fieldHeight).apply{topMargin=ui.dp(3)}
                listOf(topNameRow,topGroupRow).forEach{row->for(i in 0 until row.childCount)row.getChildAt(i).layoutParams.height=fieldHeight}
                topBar.setPadding(ui.dp(10),ui.dp(if(short)3 else 5),ui.dp(10),ui.dp(if(short)3 else 5))
                val iconSize=ui.dp(if(short)36 else 44);topIcon.layoutParams.width=iconSize;topIcon.layoutParams.height=iconSize
            }
        }else if(short!=shortLayout){
            shortLayout=short
            loaderPanel.visibility=if(short)GONE else VISIBLE
            loaderSpacing.visibility=if(short)GONE else VISIBLE
            loaderRule.visibility=if(short)GONE else VISIBLE
            compactLoader.visibility=if(short)VISIBLE else GONE
            main.setPadding(0,0,0,ui.dp(if(short)0 else 15))
            topBar.setPadding(ui.dp(10),ui.dp(if(short)2 else 5),ui.dp(10),ui.dp(if(short)2 else 5))
            val iconSize=ui.dp(if(short)46 else if(ui.compact)66 else 54)
            topIcon.layoutParams.width=iconSize;topIcon.layoutParams.height=iconSize
            listOf(topNameRow,topGroupRow).forEach{row->
                row.layoutParams.height=ui.dp(if(short)30 else 38)
                for(i in 0 until row.childCount)row.getChildAt(i).layoutParams.height=ui.dp(if(short)28 else if(i==0)30 else 34)
            }
        }
        super.onMeasure(wSpec,hSpec)
    }
    private fun refreshLoaderGuide(){
        if(loader=="None"){
            loaderIcon.setImageResource(R.drawable.dc_prism_minecraft)
            loaderTitle.text=ui.tr("Vanilla Minecraft","Обычный Minecraft")
            loaderGuide.text=ui.tr("Play the original game without mods. Select a loader on the right to create a modded instance.","Играйте без модов. Для сборки с модами выберите загрузчик справа.")
        }else{
            loaderIcon.setImageResource(R.drawable.dc_prism_loadermods)
            loaderTitle.text=loader
            loaderGuide.text=ui.tr("Create a modded instance with $loader. Choose its compatible version in the next step.","Создайте сборку с $loader. Совместимую версию загрузчика выберите на следующем шаге.")
        }
    }
    fun setVersions(rows:List<PrismTable.Row>,selected:Int=-1){
        table.setRows(rows.mapIndexed{i,r->if(i==0 && r.cells.lastOrNull()=="release")r.copy(icon=R.drawable.dc_qt_star)else r},selected)
        versionEmpty.visibility=if(rows.isEmpty())VISIBLE else GONE
        refreshLoaderGuide()
    }
    fun suggest(value:String){if(!manualName){updatingName=true;name.setText(value);updatingName=false}}
}
