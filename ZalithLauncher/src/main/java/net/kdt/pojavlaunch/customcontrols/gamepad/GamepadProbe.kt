package net.kdt.pojavlaunch.customcontrols.gamepad

import android.view.KeyEvent
import android.view.MotionEvent
import fr.spse.gamepad_remapper.GamepadHandler

/** Routes real normalized controller input to the mapping UI only.
 * No cursor, game JNI, frame loop, injected keystrokes or fake controller. */
class GamepadProbe(private val map:GamepadMap,private val gameMode:()->Boolean,private val observe:(Int,Float)->Unit):GamepadHandler {
    private var x=0f
    private var y=0f

    override fun handleGamepadInput(keycode:Int,value:Float){
        observe(keycode,value)
        val down=value>0.5f
        when(keycode){
            KeyEvent.KEYCODE_BUTTON_A->map.BUTTON_A.update(down)
            KeyEvent.KEYCODE_BUTTON_B->map.BUTTON_B.update(down)
            KeyEvent.KEYCODE_BUTTON_X->map.BUTTON_X.update(down)
            KeyEvent.KEYCODE_BUTTON_Y->map.BUTTON_Y.update(down)
            KeyEvent.KEYCODE_BUTTON_START->map.BUTTON_START.update(down)
            KeyEvent.KEYCODE_BUTTON_SELECT->map.BUTTON_SELECT.update(down)
            KeyEvent.KEYCODE_BUTTON_L1->map.SHOULDER_LEFT.update(down)
            KeyEvent.KEYCODE_BUTTON_R1->map.SHOULDER_RIGHT.update(down)
            KeyEvent.KEYCODE_BUTTON_L2,MotionEvent.AXIS_LTRIGGER->map.TRIGGER_LEFT.update(down)
            KeyEvent.KEYCODE_BUTTON_R2,MotionEvent.AXIS_RTRIGGER->map.TRIGGER_RIGHT.update(down)
            KeyEvent.KEYCODE_BUTTON_THUMBL->map.THUMBSTICK_LEFT.update(down)
            KeyEvent.KEYCODE_BUTTON_THUMBR->map.THUMBSTICK_RIGHT.update(down)
            KeyEvent.KEYCODE_DPAD_UP->map.DPAD_UP.update(down)
            KeyEvent.KEYCODE_DPAD_DOWN->map.DPAD_DOWN.update(down)
            KeyEvent.KEYCODE_DPAD_LEFT->map.DPAD_LEFT.update(down)
            KeyEvent.KEYCODE_DPAD_RIGHT->map.DPAD_RIGHT.update(down)
            KeyEvent.KEYCODE_DPAD_CENTER->{map.DPAD_UP.update(false);map.DPAD_DOWN.update(false);map.DPAD_LEFT.update(false);map.DPAD_RIGHT.update(false)}
            MotionEvent.AXIS_HAT_X->{map.DPAD_RIGHT.update(value>.85f);map.DPAD_LEFT.update(value<-.85f)}
            MotionEvent.AXIS_HAT_Y->{map.DPAD_UP.update(value<-.85f);map.DPAD_DOWN.update(value>.85f)}
            MotionEvent.AXIS_X -> if(gameMode()){x=value;direction()}
            MotionEvent.AXIS_Y -> if(gameMode()){y=value;direction()}
            MotionEvent.AXIS_Z -> if(!gameMode()){x=value;direction()}
            MotionEvent.AXIS_RZ -> if(!gameMode()){y=value;direction()}
        }
    }

    private fun direction(){
        map.DIRECTION_FORWARD.update(y<-.25f)
        map.DIRECTION_BACKWARD.update(y>.25f)
        map.DIRECTION_LEFT.update(x<-.25f)
        map.DIRECTION_RIGHT.update(x>.25f)
    }

    fun clear(){x=0f;y=0f;map.buttons.forEach{it.update(false)}}
}
