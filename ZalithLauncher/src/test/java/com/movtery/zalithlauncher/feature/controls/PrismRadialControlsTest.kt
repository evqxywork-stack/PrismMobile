package com.movtery.zalithlauncher.feature.controls

import android.app.Application
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="ru-w800dp-h400dp-land-mdpi")
class PrismRadialControlsTest {
    private fun find(view:View,predicate:(View)->Boolean):View?{
        if(predicate(view))return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),predicate)?.let{return it}
        return null
    }
    private fun layout(host:View){
        host.measure(View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));host.layout(0,0,800,400)
    }
    @Test fun radialSectorsDeadZoneAndProfileFallback(){
        val directions=listOf(0f to -80f,80f to -80f,80f to 0f,80f to 80f,0f to 80f,-80f to 80f,-80f to 0f,-80f to -80f)
        directions.forEachIndexed{i,(x,y)->assertEquals(i,RadialBindings.sector(x,y,28f))}
        assertNull(RadialBindings.sector(1f,1f,28f));assertNull(RadialBindings.sector(Float.NaN,20f,28f))
        assertEquals(RadialBindings.Profile.SURVIVAL,RadialBindings.profile("invalid"))
        assertEquals(RadialBindings.Action.SLOT1,RadialBindings.binding(RadialBindings.Profile.PVP,0,"invalid"))
        assertEquals(RadialBindings.Action.SLOT9,RadialBindings.binding(RadialBindings.Profile.PVP,0,"SLOT9"))
    }
    @Test fun realSettingsOptInAndTouchDispatchOnlyOneBalancedKey(){
        val ctl=Robolectric.buildActivity(AppCompatActivity::class.java)
        val a=ctl.get();a.setTheme(R.style.AppTheme);ctl.create().start().resume().visible()
        val prefs=PrismRadialSettings.prefs(a);prefs.edit().clear().commit()
        val ui=DesktopUi(a);val settings=ui.col();PrismRadialSettings.add(ui,settings)
        val check=find(settings){it is CheckBox} as CheckBox
        assertFalse(check.isChecked);check.performClick();assertTrue(prefs.getBoolean(PrismRadialSettings.ENABLE,false))
        prefs.edit().putString(PrismRadialSettings.PROFILE,"PVP").commit()
        val events=mutableListOf<Pair<Int,Boolean>>()
        val host=FrameLayout(a);a.setContentView(host);layout(host)
        var ready=true
        val wheel=PrismRadialControls(host,{ready},{key,down->events+=key to down},prefs)
        try{
            wheel.refresh(true)
            val trigger=host.getChildAt(0);assertEquals(View.VISIBLE,trigger.visibility);trigger.performClick();layout(host)
            assertTrue(wheel.isOpen)
            val slot=find(host){it.contentDescription=="1: Слот 1"}!!
            slot.performClick();assertFalse(wheel.isOpen)
            shadowOf(Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS)
            assertEquals(listOf(49 to true,49 to false),events)
            // Gesture: east -> sector 2 -> slot 3. Direct dispatch to the actual swiping pad.
            trigger.performClick();layout(host)
            val pad=find(host){it.contentDescription=="Проведите для выбора; нажмите для закрытия"}!!
            fun event(action:Int,x:Float,y:Float){MotionEvent.obtain(1,2,action,x,y,0).also{pad.dispatchTouchEvent(it);it.recycle()}}
            event(MotionEvent.ACTION_DOWN,20f,20f);event(MotionEvent.ACTION_MOVE,85f,20f);event(MotionEvent.ACTION_UP,85f,20f)
            assertFalse(wheel.isOpen);shadowOf(Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS)
            assertEquals(listOf(49 to true,49 to false,51 to true,51 to false),events)
            // Cancelled swipe does not emit a key and remains available to retry.
            trigger.performClick();layout(host)
            val cancelPad=find(host){it.contentDescription=="Проведите для выбора; нажмите для закрытия"}!!
            MotionEvent.obtain(3,3,MotionEvent.ACTION_DOWN,20f,20f,0).also{cancelPad.dispatchTouchEvent(it);it.recycle()}
            MotionEvent.obtain(3,4,MotionEvent.ACTION_CANCEL,80f,20f,0).also{cancelPad.dispatchTouchEvent(it);it.recycle()}
            assertEquals(4,events.size);assertTrue(wheel.isOpen)
            wheel.refresh(false);assertFalse(wheel.isOpen);assertEquals(View.GONE,trigger.visibility)
            ready=false;wheel.refresh(true);trigger.performClick();assertFalse(wheel.isOpen)
        }finally{wheel.destroy();prefs.edit().clear().commit();ctl.pause().stop().destroy()}
    }
}
