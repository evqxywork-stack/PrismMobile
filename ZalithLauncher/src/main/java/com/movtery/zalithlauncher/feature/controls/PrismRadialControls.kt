package com.movtery.zalithlauncher.feature.controls

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import net.kdt.pojavlaunch.GrabListener
import net.kdt.pojavlaunch.LwjglGlfwKeycode
import net.kdt.pojavlaunch.customcontrols.ControlLayout
import org.lwjgl.glfw.CallbackBridge
import java.util.function.BooleanSupplier
import kotlin.math.*

/** Explicit one-key shortcuts, never combat macros or automatic repeated input. */
object RadialBindings {
    enum class Action(val key: Int, val short: String, val en: String, val ru: String) {
        SLOT1(49,"1","Slot 1","Слот 1"), SLOT2(50,"2","Slot 2","Слот 2"), SLOT3(51,"3","Slot 3","Слот 3"),
        SLOT4(52,"4","Slot 4","Слот 4"), SLOT5(53,"5","Slot 5","Слот 5"), SLOT6(54,"6","Slot 6","Слот 6"),
        SLOT7(55,"7","Slot 7","Слот 7"), SLOT8(56,"8","Slot 8","Слот 8"), SLOT9(57,"9","Slot 9","Слот 9"),
        INVENTORY(69,"E","Inventory","Инвентарь"), SWAP(70,"F","Swap hand","Сменить руку"),
        CHAT(84,"T","Chat","Чат"), CAMERA(294,"F5","Camera","Камера");
        fun label(ui:DesktopUi) = ui.tr(en,ru)
    }
    enum class Profile(val en:String,val ru:String, val defaults: List<Action>) {
        SURVIVAL("Survival","Выживание",listOf(Action.INVENTORY,Action.SWAP,Action.CAMERA,Action.CHAT,Action.SLOT4,Action.SLOT3,Action.SLOT2,Action.SLOT1)),
        PVP("PvP","PvP",listOf(Action.SLOT1,Action.SLOT2,Action.SLOT3,Action.SLOT4,Action.SLOT5,Action.SLOT6,Action.SLOT7,Action.SLOT8));
        fun label(ui:DesktopUi) = ui.tr(en,ru)
    }
    fun profile(value:String?) = Profile.entries.firstOrNull { it.name==value } ?: Profile.SURVIVAL
    fun binding(profile:Profile, sector:Int, saved:String?):Action {
        require(sector in 0..7)
        return Action.entries.firstOrNull { it.name==saved } ?: profile.defaults[sector]
    }
    /** Clockwise from north, with a dead zone so taps/cancelled swipes never send a key. */
    fun sector(dx:Float,dy:Float,deadZone:Float):Int? {
        if(!dx.isFinite() || !dy.isFinite() || !deadZone.isFinite() || deadZone<=0 || hypot(dx,dy)<deadZone)return null
        val angle=atan2(dx.toDouble(),-dy.toDouble())
        return ((round(angle/(PI/4)).toInt()%8)+8)%8
    }
}

object PrismRadialSettings {
    const val PREFS = "prism_radial_controls"
    const val ENABLE = "enabled"
    const val PROFILE = "profile"
    const val POSITION = "position"
    private val sectors = listOf("↑","↗","→","↘","↓","↙","←","↖")
    fun prefs(context:Context) = context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    fun currentProfile(prefs:SharedPreferences) = RadialBindings.profile(prefs.getString(PROFILE,null))
    private fun key(profile:RadialBindings.Profile,sector:Int)="${profile.name}_$sector"
    fun action(prefs:SharedPreferences,profile:RadialBindings.Profile,sector:Int)=RadialBindings.binding(profile,sector,prefs.getString(key(profile,sector),null))

    /** Settings are added to the existing, real controls tab; no dummy entries. */
    @JvmStatic fun add(ui:DesktopUi,parent:LinearLayout) {
        val prefs=prefs(ui.context)
        val group=ui.group(parent,ui.tr("Quick actions · radial menu","Быстрые действия · радиальное меню"))
        val enabled=CheckBox(ui.context).apply {
            text=ui.tr("Show action wheel in gameplay","Показывать круг быстрых действий в игре")
            setTextColor(DesktopUi.TEXT);textSize=13f;minimumHeight=ui.dp(38)
            buttonDrawable=ui.context.getDrawable(R.drawable.dc_qt_check);buttonTintList=null
            isChecked=prefs.getBoolean(ENABLE,false)
        }
        group.addView(enabled,LinearLayout.LayoutParams(-1,-2))
        ui.line(group,ui.tr("Tap an action or swipe from the centre toward it. Each selection presses one ordinary Minecraft key once; no macros. These are the default Minecraft keyboard shortcuts; remapped keys may require your usual controls.",
            "Нажмите действие или проведите пальцем из центра в его сторону. Выбранная обычная клавиша Minecraft нажимается один раз, без макросов. Это стандартные клавиши Minecraft; при изменённой раскладке используйте свои настройки."))
        val details=ui.col();group.addView(details,LinearLayout.LayoutParams(-1,-2))
        fun render(){
            details.removeAllViews()
            details.visibility=if(enabled.isChecked)View.VISIBLE else View.GONE
            val profile=currentProfile(prefs)
            val choose=ui.button(profile.label(ui)+" ▾") {
                val profiles=RadialBindings.Profile.entries
                PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Action set","Набор действий"))
                    .setItems(profiles.map{it.label(ui)}.toTypedArray()){_,which->prefs.edit().putString(PROFILE,profiles[which].name).apply();render()}.show()
            }
            ui.settingRow(details,ui.tr("Action set","Набор действий"),choose)
            val positions=listOf(ui.tr("Top centre","Сверху по центру"),ui.tr("Bottom centre","Снизу по центру"))
            val pos=prefs.getInt(POSITION,0).coerceIn(0,1)
            ui.settingRow(details,ui.tr("Button position","Положение кнопки"),ui.button(positions[pos]+" ▾") {
                PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Button position","Положение кнопки"))
                    .setItems(positions.toTypedArray()){_,which->prefs.edit().putInt(POSITION,which).apply();render()}.show()
            })
            sectors.forEachIndexed{index,direction->
                val action=action(prefs,profile,index)
                ui.settingRow(details,direction,ui.button("${action.short} · ${action.label(ui)} ▾") {
                    PrismAlertDialog.Builder(ui.context).setTitle(ui.tr("Shortcut","Быстрая клавиша")+" $direction")
                        .setItems(RadialBindings.Action.entries.map{"${it.short} · ${it.label(ui)}"}.toTypedArray()){_,which->
                            prefs.edit().putString(key(profile,index),RadialBindings.Action.entries[which].name).apply();render()
                        }.show()
                },210)
            }
            ui.addButton(details,ui.tr("Reset this set","Сбросить этот набор")){
                prefs.edit().apply{(0..7).forEach{remove(key(profile,it))}}.apply();render()
            }
        }
        enabled.setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean(ENABLE,checked).apply();render()}
        render()
    }
}

/** Standalone game overlay. Buttons and gestures send the same single input; the panel itself never passes touches through. */
class PrismRadialControls(
    private val host:FrameLayout,
    private val ready:()->Boolean,
    private val sender:(Int,Boolean)->Unit,
    private val prefs:SharedPreferences=PrismRadialSettings.prefs(host.context),
    private val handler:Handler=Handler(Looper.getMainLooper())
) {
    private val ui=DesktopUi(host.context)
    private var allowed=false
    private var overlay:FrameLayout?=null
    private var held:Int?=null
    private val release=Runnable { releaseKey() }
    private var destroyed=false
    val isOpen:Boolean get()=overlay!=null
    private val trigger=ui.button("◉") { open() }.apply {
        contentDescription=ui.tr("Open action wheel","Открыть круг действий")
        textSize=23f;gravity=Gravity.CENTER;setPadding(0,0,0,0)
        background=round(0xB8202326.toInt(),DesktopUi.BLUE)
        elevation=ui.dp(2).toFloat();translationZ=ui.dp(3).toFloat();visibility=View.GONE
    }
    private val preferenceListener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->
        close();refresh(allowed)
    }

    init {
        host.addView(trigger,triggerParams());prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
    }
    private fun triggerParams()=FrameLayout.LayoutParams(ui.dp(44),ui.dp(44),Gravity.CENTER_HORIZONTAL or
        (if(prefs.getInt(PrismRadialSettings.POSITION,0)==1) Gravity.BOTTOM else Gravity.TOP)).apply{
        topMargin=ui.dp(6);bottomMargin=ui.dp(6)
    }
    private fun round(fill:Int,border:Int)=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(fill);setStroke(ui.dp(1),border)}
    fun refresh(allowed:Boolean) {
        this.allowed=allowed
        if(destroyed)return
        trigger.layoutParams=triggerParams()
        val shown=allowed && prefs.getBoolean(PrismRadialSettings.ENABLE,false)
        if(!shown){close();releaseKey()}
        trigger.visibility=if(shown && !isOpen)View.VISIBLE else View.GONE
    }
    fun close():Boolean {
        val modal=overlay?:return false
        overlay=null;host.removeView(modal)
        trigger.visibility=if(allowed && !destroyed && prefs.getBoolean(PrismRadialSettings.ENABLE,false))View.VISIBLE else View.GONE
        return true
    }
    private fun releaseKey(){
        handler.removeCallbacks(release)
        val key=held?:return;held=null;runCatching{sender(key,false)}
    }
    private fun choose(action:RadialBindings.Action){
        if(!isOpen)return
        close()
        if(!allowed || !prefs.getBoolean(PrismRadialSettings.ENABLE,false)||!ready())return
        releaseKey()
        try {
            held=action.key;sender(action.key,true);handler.postDelayed(release,55L)
        }catch(_:RuntimeException){releaseKey()}
    }
    private fun open(){
        if(destroyed || !allowed || isOpen || !ready() || !prefs.getBoolean(PrismRadialSettings.ENABLE,false))return
        val side=minOf(ui.dp(292),minOf(host.width,host.height)-ui.dp(12))
        if(side<ui.dp(176))return
        val modal=FrameLayout(host.context).apply {
            setBackgroundColor(0x77000000);isClickable=true;isFocusable=true;isMotionEventSplittingEnabled=false
            elevation=ui.dp(8).toFloat();translationZ=ui.dp(8).toFloat()
            setOnClickListener{close()}
        }
        val ring=FrameLayout(host.context).apply{background=round(0xF2202326.toInt(),DesktopUi.BLUE);isClickable=true;isMotionEventSplittingEnabled=false}
        modal.addView(ring,FrameLayout.LayoutParams(side,side,Gravity.CENTER))
        val profile=PrismRadialSettings.currentProfile(prefs)
        val actions=(0..7).map{PrismRadialSettings.action(prefs,profile,it)}
        val width=(side*.25f).roundToInt();val height=(side*.19f).roundToInt();val radius=side*.355f
        val buttons=actions.mapIndexed{index,action->
            ui.button(action.short){choose(action)}.apply {
                textSize=15f;setPadding(0,0,0,0)
                contentDescription="${action.short}: ${action.label(ui)}"
                val a=index*PI/4
                val x=(side/2f+sin(a)*radius-width/2f).roundToInt()
                val y=(side/2f-cos(a)*radius-height/2f).roundToInt()
                ring.addView(this,FrameLayout.LayoutParams(width,height).apply{leftMargin=x;topMargin=y})
            }
        }
        val pad=ui.button(ui.tr("Swipe\n×","Свайп\n×")){close()}.apply {
            contentDescription=ui.tr("Swipe to select; tap to close","Проведите для выбора; нажмите для закрытия")
            background=round(DesktopUi.HEADER,DesktopUi.EDGE);setPadding(0,0,0,0);textSize=12f
        }
        fun highlight(selected:Int?){buttons.forEachIndexed{i,b->
            b.background=ui.clickBox(if(i==selected)DesktopUi.SELECT else DesktopUi.HEADER,if(i==selected)DesktopUi.BLUE else DesktopUi.EDGE)
        }}
        var startX=0f;var startY=0f;var pointer=-1;var cancelled=false
        pad.setOnTouchListener { v,event ->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{startX=event.x;startY=event.y;pointer=event.getPointerId(0);cancelled=false;true}
                MotionEvent.ACTION_POINTER_DOWN->{cancelled=true;highlight(null);true}
                MotionEvent.ACTION_MOVE->{
                    val i=event.findPointerIndex(pointer)
                    if(!cancelled && i>=0)highlight(RadialBindings.sector(event.getX(i)-startX,event.getY(i)-startY,ui.dp(28).toFloat()))
                    true
                }
                MotionEvent.ACTION_UP->{
                    val sector=if(cancelled || event.getPointerId(0)!=pointer)null else
                        RadialBindings.sector(event.x-startX,event.y-startY,ui.dp(28).toFloat())
                    pointer=-1;highlight(null)
                    if(!cancelled){if(sector==null)v.performClick() else choose(actions[sector])}
                    true
                }
                MotionEvent.ACTION_CANCEL->{pointer=-1;cancelled=true;highlight(null);true}
                else->true
            }
        }
        val padSize=(side*.30f).roundToInt()
        ring.addView(pad,FrameLayout.LayoutParams(padSize,padSize,Gravity.CENTER))
        overlay=modal;host.addView(modal,FrameLayout.LayoutParams(-1,-1));trigger.visibility=View.GONE
    }
    fun destroy(){
        destroyed=true;close();releaseKey();prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener);host.removeView(trigger)
    }

    companion object {
        /** Lifecycle and grab/drawer transitions all gate the overlay; editor and hidden controls stay untouched. */
        @JvmStatic fun attach(activity:AppCompatActivity,host:FrameLayout,control:ControlLayout,drawer:DrawerLayout,gameReady:BooleanSupplier):PrismRadialControls {
            var resumed=activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            var drawerOpen=false
            var grabbing=CallbackBridge.isGrabbing()
            fun canShow()=resumed && grabbing && !drawerOpen && control.controlsVisible() && !control.modifiable
            val wheel=PrismRadialControls(host,ready={
                if(!canShow() || !gameReady.asBoolean) false else {
                    val mods=CallbackBridge.getCurrentMods()
                    if(mods and (LwjglGlfwKeycode.GLFW_MOD_ALT or LwjglGlfwKeycode.GLFW_MOD_CONTROL or LwjglGlfwKeycode.GLFW_MOD_SHIFT)!=0){
                        Toast.makeText(activity,DesktopUi(activity).tr("Release modifier keys first","Сначала отпустите Ctrl, Alt и Shift"),Toast.LENGTH_SHORT).show();false
                    }else true
                }
            },sender={ key,down-> CallbackBridge.sendKeyPress(key,CallbackBridge.getCurrentMods(),down) })
            fun refresh(){wheel.refresh(canShow())}
            val grab=GrabListener { value->grabbing=value;refresh() }
            val listener=object:DrawerLayout.SimpleDrawerListener(){
                override fun onDrawerSlide(drawerView:View,slideOffset:Float){val next=slideOffset>0f;if(next!=drawerOpen){drawerOpen=next;refresh()}}
                override fun onDrawerOpened(drawerView:View){drawerOpen=true;refresh()}
                override fun onDrawerClosed(drawerView:View){drawerOpen=false;refresh()}
            }
            control.setControlStateListener(Runnable{refresh()})
            drawer.addDrawerListener(listener);CallbackBridge.addGrabListener(grab)
            activity.lifecycle.addObserver(LifecycleEventObserver{_,event->
                when(event){
                    Lifecycle.Event.ON_RESUME->{resumed=true;refresh()}
                    Lifecycle.Event.ON_PAUSE->{resumed=false;refresh()}
                    Lifecycle.Event.ON_DESTROY->{control.setControlStateListener(null);drawer.removeDrawerListener(listener);CallbackBridge.removeGrabListener(grab);wheel.destroy()}
                    else->Unit
                }
            })
            refresh();return wheel
        }
    }
}
