package com.movtery.zalithlauncher.ui.dotcraft

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.widget.AppCompatButton
import com.movtery.zalithlauncher.setting.unit.BooleanSettingUnit
import com.movtery.zalithlauncher.setting.unit.IntSettingUnit
import com.movtery.zalithlauncher.setting.unit.StringSettingUnit
import androidx.appcompat.app.AlertDialog
import kotlin.math.roundToInt

/** Original Qt-like Android widgets. No desktop or Zalith UI assets are reused here. */
class DesktopUi(val context: Context) {
    companion object {
        val BG = Color.rgb(20,22,24)
        val WINDOW = Color.rgb(32,35,38)
        val TABLE = Color.rgb(22,25,27)
        val ALT = Color.rgb(28,31,34)
        val HEADER = Color.rgb(41,44,48)
        val SETTINGS = Color.rgb(26,29,32)
        val SETTINGS_TAB = Color.rgb(36,39,43)
        val SELECT = Color.rgb(33,66,85)
        val PANEL = Color.rgb(32,35,38)
        val TOOL = Color.rgb(41,44,48)
        val EDGE = Color.rgb(57,62,66)
        val TEXT = Color.rgb(242,242,242)
        val MUTED = Color.rgb(170,176,182)
        val BLUE = Color.rgb(61,174,233)
        val GREEN = Color.rgb(74,203,113)
        val MODERN_BG=0xFF17191C.toInt()
        val MODERN_SURFACE=0xFF1D2024.toInt()
        val MODERN_ELEVATED=0xFF272B30.toInt()
        val MODERN_SELECTED=0xFF303841.toInt()
        val MODERN_INK=0xFF202429.toInt()
        val NOVA_ROW=0xFF202329.toInt()
        val NOVA_BG=0xFF14171C.toInt()
        val NOVA_SURFACE=0xFF1C2027.toInt()
        val NOVA_ELEVATED=0xFF282D35.toInt()
        val NOVA_SELECTED=0xFF28374B.toInt()
        val NOVA_TEXT=0xFFF1F2F5.toInt()
        val NOVA_ACCENT=0xFFB2CBF4.toInt()
        val NOVA_LINK=0xFFB7CDF0.toInt()
        val NOVA_EDGE=0xFF39424F.toInt()
        val NOVA_MUTED=0xFFACB5C4.toInt()
        val NOVA_SUCCESS=0xFF87BA9B.toInt()
    }
    val compact = PrismLayoutDensity.compact(context)
    val modern = PrismAppearance.isModern(context)
    val next=PrismAppearance.isNext(context)
    val nova=PrismAppearance.isNova(context)
    private val nextOptions=if(next)PrismNextPreferences.get(context)else null
    val accent=nextOptions?.accent?.color?:if(nova)NOVA_ACCENT else BLUE
    val selectedColor=nextOptions?.selectedColor?:if(nova)NOVA_SELECTED else MODERN_SELECTED
    val surface = nextOptions?.panelColor?:if(nova)NOVA_SURFACE else if(modern) MODERN_SURFACE else PANEL
    val canvas = nextOptions?.backdrop?.color?:if(nova)NOVA_BG else if(modern) MODERN_BG else TABLE
    val edge=if(nova)NOVA_EDGE else EDGE
    val link=if(nova)NOVA_LINK else BLUE
    fun iconRes(id:Int)=if(nova)PrismNovaIcons.resolve(id) else id
    private fun color(value:Int)=if(nova)when(value){BLUE->link;TEXT->NOVA_TEXT;MUTED->NOVA_MUTED;GREEN->NOVA_SUCCESS;EDGE->NOVA_EDGE;else->value}else value
    fun tr(en: String, ru: String) = if (context.resources.configuration.locales[0].language == "ru") ru else en
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    fun col() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    // Nova: island-like controls, curved navigation and a calm blue accent. Keep actual content flat.
    private fun mapped(fill:Int)=when{
        next->when(fill){MODERN_BG,TABLE,SETTINGS->canvas;MODERN_SURFACE,PANEL,HEADER,SETTINGS_TAB->surface;MODERN_ELEVATED->nextOptions!!.raisedColor;MODERN_SELECTED,SELECT->selectedColor;BLUE->accent;else->fill}
        nova->when(fill){BG,TABLE,SETTINGS,MODERN_BG->canvas;WINDOW,PANEL,HEADER,SETTINGS_TAB,MODERN_SURFACE->surface;ALT,MODERN_ELEVATED->NOVA_ELEVATED;SELECT,MODERN_SELECTED->selectedColor;BLUE->accent;EDGE->edge;else->fill}
        else->fill
    }
    fun modernBox(fill:Int=MODERN_SURFACE,radius:Int=4,edge:Int=fill)=GradientDrawable().apply {
        setColor(mapped(fill))
        if(edge!=fill)setStroke(dp(1),mapped(edge))
        cornerRadius=dp(if(nova)radius.coerceIn(0,24)else radius.coerceIn(0,4)).toFloat()
    }
    fun box(fill: Int = PANEL, edge: Int = EDGE, radius: Int = 4) = GradientDrawable().apply {
        setColor(if(modern)mapped(fill) else fill)
        if(!modern || edge!=fill)setStroke(dp(1),if(modern)mapped(edge)else edge)
        cornerRadius=dp(if(modern)(if(nova)if(radius==0)0 else radius.coerceIn(12,24)else radius.coerceIn(0,4)) else radius.coerceIn(0,2)).toFloat()
    }
    /** Selection belongs to lists and tabs, not to every affirmative command. */
    fun clickBox(fill:Int=PANEL,edge:Int=EDGE) = RippleDrawable(ColorStateList.valueOf(if(nova)0x26FFFFFF else 0x18FFFFFF),box(fill,edge),if(nova)modernBox(Color.WHITE,12)else null)
    /** Full-width unboxed rows; only selected or pressed rows acquire a fill. */
    fun flatRow(selected:Boolean=false, base:Int=Color.TRANSPARENT):RippleDrawable {
        val content=modernBox(if(selected)MODERN_SELECTED else base,if(nova)14 else 0)
        return RippleDrawable(ColorStateList.valueOf(0x24FFFFFF),content,modernBox(Color.WHITE,if(nova)14 else 0))
    }
    fun novaSelection(selected:Boolean,base:Int=Color.TRANSPARENT,outlined:Boolean=false):RippleDrawable{
        val fill=if(selected)NOVA_SELECTED else base
        val body=modernBox(fill,10,if(outlined)if(selected)0xFF526C90.toInt() else NOVA_EDGE else fill)
        val shape=if(selected)android.graphics.drawable.LayerDrawable(arrayOf(body,modernBox(accent,2))).apply{
            setLayerGravity(1,Gravity.START or Gravity.CENTER_VERTICAL)
            setLayerWidth(1,dp(3));setLayerInset(1,dp(1),dp(10),0,dp(10))
        }else body
        return RippleDrawable(ColorStateList.valueOf(0x20FFFFFF),shape,modernBox(Color.WHITE,10))
    }
    fun novaPicker(view:View){
        if(!nova)return
        view.background=RippleDrawable(ColorStateList.valueOf(0x22FFFFFF),modernBox(NOVA_BG,8,NOVA_EDGE),modernBox(Color.WHITE,8))
    }
    fun buttonIcon(button:Button,id:Int,primary:Boolean=false){
        if(!nova)return
        val icon=context.getDrawable(id)?.mutate()?.apply{
            setTint(if(primary)MODERN_INK else NOVA_MUTED);setBounds(0,0,dp(17),dp(17))
        }
        button.setCompoundDrawablesRelative(icon,null,null,null);button.compoundDrawablePadding=dp(7)
    }
    fun commandBox(primary:Boolean=false):android.graphics.drawable.Drawable {
        if(nova){
            val shape=android.graphics.drawable.StateListDrawable().apply{
                addState(intArrayOf(-android.R.attr.state_enabled),modernBox(NOVA_SURFACE,10))
                addState(intArrayOf(android.R.attr.state_pressed),modernBox(if(primary)PrismNextPreferences.blend(accent,Color.BLACK,12)else NOVA_SELECTED,10))
                addState(intArrayOf(android.R.attr.state_focused),modernBox(if(primary)accent else NOVA_ELEVATED,10,accent))
                addState(intArrayOf(),modernBox(if(primary)accent else NOVA_ELEVATED,10,if(primary)accent else NOVA_EDGE))
            }
            return RippleDrawable(ColorStateList.valueOf(if(primary)0x220C1434 else 0x28FFFFFF),shape,modernBox(Color.WHITE,10))
        }
        return android.graphics.drawable.StateListDrawable().apply {
        if(modern){
            addState(intArrayOf(-android.R.attr.state_enabled),modernBox(MODERN_BG,4,MODERN_ELEVATED))
            addState(intArrayOf(android.R.attr.state_pressed),modernBox(if(primary)if(next||nova)PrismNextPreferences.blend(accent,Color.BLACK,15)else Color.rgb(45,147,204) else MODERN_SELECTED,10))
            addState(intArrayOf(android.R.attr.state_focused),modernBox(if(primary)BLUE else MODERN_ELEVATED,if(nova)8 else 10,BLUE))
            addState(intArrayOf(),modernBox(if(primary)BLUE else MODERN_ELEVATED,if(nova)6 else 4,if(primary)BLUE else EDGE))
        }else{
            addState(intArrayOf(-android.R.attr.state_enabled),box(TABLE,EDGE,1))
            addState(intArrayOf(android.R.attr.state_pressed),box(SELECT,BLUE,1))
            addState(intArrayOf(android.R.attr.state_focused),box(HEADER,BLUE,1))
            addState(intArrayOf(android.R.attr.state_hovered),box(Color.rgb(51,55,59),if(primary)BLUE else MUTED,1))
            addState(intArrayOf(),box(HEADER,if(primary)BLUE else EDGE,1))
        }
    }
    }
    fun tabBox(selected:Boolean):android.graphics.drawable.Drawable = if(nova)android.graphics.drawable.LayerDrawable(arrayOf(
        modernBox(if(selected)NOVA_ROW else Color.TRANSPARENT,8),
        modernBox(if(selected)accent else Color.TRANSPARENT,2)
    )).apply{setLayerGravity(1,Gravity.BOTTOM);setLayerHeight(1,dp(2));setLayerInset(1,dp(9),0,dp(9),0)} else if(modern)
        android.graphics.drawable.LayerDrawable(arrayOf(modernBox(if(selected)MODERN_SELECTED else Color.TRANSPARENT,0),GradientDrawable().apply{setColor(if(selected)accent else Color.TRANSPARENT)})).apply{setLayerGravity(1,Gravity.BOTTOM);setLayerHeight(1,dp(2))}
    else android.graphics.drawable.LayerDrawable(arrayOf(
        box(if(selected) HEADER else SETTINGS_TAB, EDGE, 1),
        GradientDrawable().apply{setColor(if(selected)accent else Color.TRANSPARENT)}
    )).apply {
        setLayerGravity(1,Gravity.BOTTOM)
        setLayerHeight(1,dp(2))
    }
    fun fieldBox()=android.graphics.drawable.StateListDrawable().apply{
        addState(intArrayOf(android.R.attr.state_focused),if(modern)modernBox(MODERN_BG,if(nova)8 else 10,BLUE)else box(TABLE,BLUE))
        addState(intArrayOf(),if(modern)modernBox(MODERN_BG,if(nova)8 else 10,if(nova)NOVA_EDGE else MODERN_ELEVATED)else box(TABLE,EDGE))
    }
    fun emptyState(value:String)=text(value,13,MUTED).apply{
        gravity=Gravity.CENTER_VERTICAL;setPadding(dp(9),dp(8),dp(9),dp(8))
    }
    private val regular by lazy { runCatching { Typeface.createFromAsset(context.assets,"dotcraft-fonts/NotoSans-Regular.ttf") }.getOrElse { Typeface.DEFAULT } }
    private val boldface by lazy { runCatching { Typeface.createFromAsset(context.assets,"dotcraft-fonts/NotoSans-Bold.ttf") }.getOrElse { Typeface.DEFAULT_BOLD } }
    fun text(value:String, sp:Int=13, color:Int=TEXT,bold:Boolean=false) = TextView(context).apply { if(modern)setTag(com.movtery.zalithlauncher.R.id.prism_native_widget,true);text=value;setTextSize(sp.toFloat());setTextColor(this@DesktopUi.color(color));includeFontPadding=false;gravity=Gravity.CENTER_VERTICAL;typeface=if(bold)boldface else regular }
    fun edit(hint:String,value:String="") = EditText(context).apply { if(modern)setTag(com.movtery.zalithlauncher.R.id.prism_native_widget,true);setSingleLine();setTextColor(color(TEXT));setHintTextColor(color(MUTED));this.hint=hint;setText(value);textSize=14f;setPadding(dp(10),dp(4),dp(10),dp(4));background=fieldBox();includeFontPadding=false;typeface=regular; }
    fun button(value:String, primary:Boolean=false, action:()->Unit) = AppCompatButton(context).apply {
        if(modern)setTag(com.movtery.zalithlauncher.R.id.prism_native_widget,true)
        isAllCaps=false; text=value; setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(MUTED,if(modern&&primary)MODERN_INK else TEXT)));textSize=13f;typeface=if(nova&&primary)boldface else regular;includeFontPadding=false;minHeight=0;minimumHeight=0;minWidth=0;minimumWidth=0;
        gravity=Gravity.CENTER;maxLines=if(nova)4 else 3;ellipsize=TextUtils.TruncateAt.END;setPadding(dp(if(nova)14 else 10),dp(4),dp(if(nova)14 else 10),dp(4));backgroundTintList=null;stateListAnimator=null;elevation=0f;background=commandBox(primary);if(nova)animatePress(this);if(!modern)DesktopInput.pointer(this);setOnClickListener{action()}
    }
    /** Short native feedback, respects global Android animation settings and never changes hit bounds. */
    fun animatePress(view:View){
        if(!nova||!android.animation.ValueAnimator.areAnimatorsEnabled())return
        fun animation(scale:Float,duration:Long)=android.animation.AnimatorSet().apply{
            playTogether(android.animation.ObjectAnimator.ofFloat(view,View.SCALE_X,scale),android.animation.ObjectAnimator.ofFloat(view,View.SCALE_Y,scale))
            setDuration(duration)
        }
        view.stateListAnimator=android.animation.StateListAnimator().apply{
            addState(intArrayOf(android.R.attr.state_pressed,android.R.attr.state_enabled),animation(.97f,90))
            addState(intArrayOf(),animation(1f,140))
        }
    }
    fun rule(parent:LinearLayout){parent.addView(View(context).apply{setBackgroundColor(edge)},LinearLayout.LayoutParams(-1,dp(1)).apply{topMargin=dp(3);bottomMargin=dp(3)})}
    fun addButton(parent:LinearLayout, value:String,primary:Boolean=false,action:()->Unit):Button { val b=button(value,primary,action);b.minimumHeight=dp(if(modern)44 else if(compact)34 else 40);parent.addView(b,LinearLayout.LayoutParams(-2,-2).apply{gravity=Gravity.START;setMargins(0,dp(3),0,dp(3))});return b }
    fun settingAction(parent:LinearLayout,label:String,action:()->Unit):Button {
        if(!nova)return addButton(parent,label,action=action)
        val b=button(label,false,action).apply{
            background=flatRow();gravity=Gravity.CENTER_VERTICAL or Gravity.START
            minimumHeight=dp(44);setPadding(dp(3),dp(5),dp(8),dp(5))
            val arrow=context.getDrawable(com.movtery.zalithlauncher.R.drawable.nova_chevron)?.apply{setBounds(0,0,dp(16),dp(16))}
            setCompoundDrawablesRelative(null,null,arrow,null);compoundDrawablePadding=dp(10)
        }
        parent.addView(b,LinearLayout.LayoutParams(-1,-2));return b
    }
    /** A radio-style list entry for mutually exclusive choices, with a single touch target. */
    fun choiceRow(parent:LinearLayout,label:String,description:String,selected:Boolean,enabled:Boolean=true,action:()->Unit) {
        val item=row().apply {
            gravity=Gravity.CENTER_VERTICAL;isEnabled=enabled;isSelected=selected;isFocusable=enabled
            contentDescription=label
            androidx.core.view.ViewCompat.setStateDescription(this,description)
            background=if(modern)flatRow(selected) else android.graphics.drawable.ColorDrawable(if(selected)SELECT else groupFill)
            setPadding(dp(6),dp(5),dp(6),dp(5));minimumHeight=dp(if(PrismLayoutDensity.get(context)==PrismLayoutDensity.Mode.DESKTOP && compact)40 else 44)
            if(enabled)setOnClickListener{action()}
        }
        val checked=RadioButton(context).apply {
            isChecked=selected;isEnabled=enabled;isClickable=false;isFocusable=false
            buttonDrawable=context.getDrawable(com.movtery.zalithlauncher.R.drawable.dc_qt_radio)
            buttonTintList=null;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(0,0,0,0)
        }
        item.addView(checked,LinearLayout.LayoutParams(dp(26),-2))
        val labels=col().apply {importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS}
        labels.addView(text(label,13,if(enabled)TEXT else MUTED))
        if(description.isNotBlank())labels.addView(text(description,11,MUTED).apply{setPadding(0,dp(2),0,0)})
        item.addView(labels,LinearLayout.LayoutParams(0,-2,1f))
        parent.addView(item,LinearLayout.LayoutParams(-1,-2))
    }
    fun tool(parent:LinearLayout,value:String,action:()->Unit):Button{val b=button(value,false,action);parent.addView(b,LinearLayout.LayoutParams(-2,dp(36)).apply{marginEnd=dp(3)});return b}
    fun title(parent:LinearLayout,value:String){parent.addView(text(value,16,TEXT,true).apply{setPadding(dp(5),dp(7),dp(5),dp(6))})}
    fun line(parent:LinearLayout,value:String){if(modern&&value.isBlank())return;parent.addView(text(value,13,MUTED).apply{setPadding(dp(2),dp(if(compact)3 else 6),dp(2),dp(if(compact)3 else 6))})}
    fun scrolling(content:View) = ScrollView(context).apply{isFillViewport=false;addView(content,FrameLayout.LayoutParams(-1,-2))}
    fun toggle(parent:LinearLayout,label:String,unit:BooleanSettingUnit) {
        if(nova){
            val field=androidx.appcompat.widget.SwitchCompat(context).apply{
                setTag(com.movtery.zalithlauncher.R.id.prism_native_widget,true)
                text=label;setTextColor(NOVA_TEXT);textSize=13f;typeface=regular
                includeFontPadding=false;switchPadding=dp(12);minimumHeight=dp(44)
                setPadding(dp(2),dp(5),dp(2),dp(5));isChecked=unit.getValue()
                val states=arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf())
                thumbTintList=ColorStateList(states,intArrayOf(NOVA_ACCENT,NOVA_MUTED))
                trackTintList=ColorStateList(states,intArrayOf(0xFF586E91.toInt(),0xFF3B4553.toInt()))
                setOnCheckedChangeListener{_,v->unit.put(v).save()}
            }
            parent.addView(field,LinearLayout.LayoutParams(-1,-2))
            return
        }
        val field=CheckBox(context).apply{
            text=label;setTextColor(TEXT);textSize=13f;typeface=regular;includeFontPadding=false
            buttonDrawable=context.getDrawable(com.movtery.zalithlauncher.R.drawable.dc_qt_check)
            buttonTintList=null;compoundDrawablePadding=dp(8);isChecked=unit.getValue()
            setOnCheckedChangeListener{_,v->unit.put(v).save()}
            minHeight=dp(if(compact)30 else 38);setPadding(dp(2),dp(if(compact)3 else 6),dp(2),dp(if(compact)3 else 6))
        }
        parent.addView(field,LinearLayout.LayoutParams(-1,-2))
    }
    var groupFill=if(modern)MODERN_SURFACE else SETTINGS
    fun tab(value:String,selected:Boolean,action:()->Unit)=button(value,false,action).apply{
        background=RippleDrawable(ColorStateList.valueOf(0x18FFFFFF),tabBox(selected),null)
        setTextColor(if(selected)TEXT else MUTED);typeface=if(modern&&selected)boldface else regular
        gravity=Gravity.CENTER;setPadding(dp(12),0,dp(12),0);isSelected=selected
    }
    fun group(parent:LinearLayout,label:String,overrideChecked:Boolean?=null,overrideEnabled:Boolean=false,onOverride:((Boolean)->Unit)?=null):LinearLayout {
        val wrapper=col().apply{
            background=if(nova)modernBox(NOVA_SURFACE,12,NOVA_EDGE)else if(modern)null else box(groupFill,EDGE,1)
            setPadding(dp(if(nova)12 else if(modern)6 else if(compact)8 else 10),dp(if(nova)11 else if(modern)5 else if(compact)5 else 7),dp(if(nova)12 else if(modern)6 else if(compact)8 else 10),dp(if(nova)11 else if(modern)5 else if(compact)5 else 7))
        }
        parent.addView(wrapper,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(if(modern)5 else if(compact)3 else 7);bottomMargin=dp(if(modern)5 else if(compact)3 else 5)})
        if(overrideChecked!=null&&overrideEnabled){
            val check=CheckBox(context).apply{
                text=label;typeface=boldface;textSize=14f;setTextColor(TEXT)
                buttonDrawable=context.getDrawable(com.movtery.zalithlauncher.R.drawable.dc_qt_check);buttonTintList=null
                setPadding(0,0,0,0);compoundDrawablePadding=dp(8);isChecked=overrideChecked
                onOverride?.let{cb->setOnCheckedChangeListener{_,selected->cb(selected)}}
            }
            wrapper.addView(check,LinearLayout.LayoutParams(-1,dp(34)))
        }else if(nova){
            val heading=row().apply{gravity=Gravity.CENTER_VERTICAL}
            heading.addView(View(context).apply{background=modernBox(accent,2)},LinearLayout.LayoutParams(dp(3),dp(17)).apply{marginEnd=dp(8)})
            heading.addView(text(label,14,TEXT,true),LinearLayout.LayoutParams(0,-2,1f))
            wrapper.addView(heading,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
        }else wrapper.addView(text(label,if(modern)14 else 13,TEXT,modern),LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(if(compact)3 else 6)})
        wrapper.addView(View(context).apply{setBackgroundColor(edge)},LinearLayout.LayoutParams(-1,dp(1)).apply{bottomMargin=dp(3)})
        val g=col()
        wrapper.addView(g,LinearLayout.LayoutParams(-1,-2));return g
    }

    /** Size a compact action cluster against its label; stack them at mobile widths. */
    private class DetailRow(context:Context,private val label:View,private val value:View,private val preferred:Int,private val spacing:Int,private val stretch:Boolean):LinearLayout(context){
        init{gravity=Gravity.CENTER_VERTICAL;addView(label);addView(value)}
        override fun onMeasure(wSpec:Int,hSpec:Int){
            val narrow=MeasureSpec.getSize(wSpec)<preferred+spacing*2+(140*resources.displayMetrics.density).roundToInt()
            val orientationWanted=if(narrow)VERTICAL else HORIZONTAL
            val fieldWidth=if(narrow)-1 else if(stretch)maxOf(preferred,MeasureSpec.getSize(wSpec)*3/5) else preferred
            if(orientation!=orientationWanted||label.layoutParams==null||((label.layoutParams as? LayoutParams)?.width!=(if(narrow)-1 else 0))||value.layoutParams?.width!=fieldWidth){
                orientation=orientationWanted
                label.layoutParams=if(narrow)LayoutParams(-1,-2)else LayoutParams(0,-2,1f)
                value.layoutParams=if(narrow)LayoutParams(-1,-2).apply{topMargin=spacing/2}else LayoutParams(fieldWidth,-2).apply{marginStart=spacing}
            }
            super.onMeasure(wSpec,hSpec)
        }
    }
    fun settingRow(parent:LinearLayout,label:String,control:View,fieldWidth:Int=172){
        if(nova&&control is Button&&control.text.endsWith("▾")){
            novaPicker(control);control.gravity=Gravity.CENTER_VERTICAL or Gravity.START
            control.setPadding(dp(10),dp(4),dp(9),dp(4))
        }
        val title=text(label,13).apply{setPadding(0,dp(if(compact)4 else 7),0,dp(if(compact)4 else 7))}
        val actualWidth=if(nova)fieldWidth.coerceAtMost(if(compact)184 else 168)else fieldWidth
        val r=DetailRow(context,title,control,dp(actualWidth),dp(10),!nova && compact && (control is Button || control is EditText) && fieldWidth>=200)
        r.setPadding(0,dp(if(compact)1 else 3),0,dp(if(compact)1 else 3))
        parent.addView(r,LinearLayout.LayoutParams(-1,-2))
    }
    fun valueRow(parent:LinearLayout,label:String,value:String,wide:Boolean=false,fieldWidth:Int=140,click:(()->Unit)?=null){
        val t=text(value,13,TEXT).apply{
            gravity=Gravity.END or Gravity.CENTER_VERTICAL;setPadding(dp(8),dp(6),dp(8),dp(6));minHeight=dp(34)
            if(click!=null){background=clickBox(TABLE,EDGE);setOnClickListener{click()}}
            setSingleLine(false);maxLines=2;ellipsize=TextUtils.TruncateAt.END
        }
        settingRow(parent,label,t,fieldWidth.coerceIn(120,220))
    }

    fun slider(parent:LinearLayout,label:String,unit:IntSettingUnit,min:Int,max:Int,step:Int,suffix:String="",wide:Boolean=false) {
        val control=row().apply{gravity=Gravity.CENTER_VERTICAL}
        val value=text("",13,TEXT,true).apply{gravity=Gravity.CENTER;background=fieldBox();contentDescription=label}
        fun update(){value.text="${unit.getValue()}$suffix"};update()
        val minus=button("−"){unit.put((unit.getValue()-step).coerceIn(min,max)).save();update()}.apply{contentDescription=tr("Decrease","Уменьшить")+" "+label}
        val plus=button("+"){unit.put((unit.getValue()+step).coerceIn(min,max)).save();update()}.apply{contentDescription=tr("Increase","Увеличить")+" "+label}
        value.setOnClickListener{val input=edit(label,unit.getValue().toString()).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER};com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(context).setTitle(label).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->input.text.toString().toIntOrNull()?.let{unit.put(it.coerceIn(min,max)).save();update()}}.show()}
        if(nova){minus.background=flatRow();plus.background=flatRow();value.minimumHeight=dp(44)}
        control.addView(minus,LinearLayout.LayoutParams(dp(if(nova)44 else 40),dp(if(nova)44 else 38)))
        control.addView(value,LinearLayout.LayoutParams(0,dp(if(nova)44 else 38),1f).apply{marginStart=dp(3);marginEnd=dp(3)})
        control.addView(plus,LinearLayout.LayoutParams(dp(if(nova)44 else 40),dp(if(nova)44 else 38)))
        settingRow(parent,label,control,180)
    }
    fun choose(parent:LinearLayout,label:String,unit:StringSettingUnit,ids:List<String>,names:List<String> = ids,currentIndex:Int=ids.indexOf(unit.getValue()),fallbackLabel:String=unit.getValue()) {
        var current=currentIndex
        val b=button("${names.getOrNull(current)?:fallbackLabel} ▾"){}.apply{minHeight=dp(38);minimumHeight=dp(38);gravity=Gravity.CENTER_VERTICAL or Gravity.START}
        b.isEnabled=ids.isNotEmpty();b.contentDescription=label
        settingRow(parent,label,b,230)
        b.setOnClickListener{
            if(ids.isNotEmpty()) PrismMenu.show(b,label,names.mapIndexed{i,name->
                PrismMenu.Item(name,selected=i==current){unit.put(ids[i]).save();current=i;b.text="${names[i]} ▾"}
            },300)
        }
    }
    fun stringEdit(parent:LinearLayout,label:String,unit:StringSettingUnit){
        val b=button(unit.getValue().ifBlank{tr("Default","По умолчанию")}){}.apply{minimumHeight=dp(38)}
        settingRow(parent,label,b,230)
        b.setOnClickListener{val input=edit(label,unit.getValue());com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog.Builder(context).setTitle(label).setView(input).setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok){_,_->unit.put(input.text.toString()).save();b.text=unit.getValue().ifBlank{tr("Default","По умолчанию")}}.show()}
    }
}
