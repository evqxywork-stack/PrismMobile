package net.kdt.pojavlaunch.fragments

import android.content.Context
import android.hardware.input.InputManager
import android.os.Bundle
import android.view.InputDevice
import android.view.LayoutInflater
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import com.movtery.zalithlauncher.feature.version.Version
import net.kdt.pojavlaunch.customcontrols.gamepad.InstanceGamepadProfile
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.movtery.anim.AnimPlayer
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.ui.dotcraft.DesktopUi
import com.movtery.zalithlauncher.ui.dotcraft.PrismAlertDialog
import com.movtery.zalithlauncher.ui.dotcraft.PrismSkin
import com.movtery.zalithlauncher.ui.dotcraft.PrismWindow
import com.movtery.zalithlauncher.ui.fragment.FragmentWithAnim
import fr.spse.gamepad_remapper.RemapperManager
import fr.spse.gamepad_remapper.RemapperView
import net.kdt.pojavlaunch.customcontrols.gamepad.Gamepad
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadMapperAdapter
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadMapStore
import net.kdt.pojavlaunch.customcontrols.gamepad.GamepadProbe
import net.kdt.pojavlaunch.Tools
import java.util.Locale

/** Real mapping editor and live controller test using the same normalized event
 * remapper as the game. The tester never sends events to the Minecraft process. */
class GamepadMapperFragment: FragmentWithAnim(),InputManager.InputDeviceListener {
    companion object {
        const val TAG = "GamepadMapperFragment"
        private const val ARG_INSTANCE = "gamepad_instance"
        fun instanceArguments(version:Version)=Bundle().apply{putParcelable(ARG_INSTANCE,version)}
    }
    private var instanceDir:File?=null
    private var draft:InstanceGamepadProfile?=null
    private var baseline:String?=null
    private var profileLabel:TextView?=null
    private fun profileDescription(dir:File):String=when(InstanceGamepadProfile.status(dir)){
        InstanceGamepadProfile.Status.CUSTOM -> tr("Custom instance profile · save to apply changes","Профиль сборки · сохраните изменения")
        InstanceGamepadProfile.Status.INHERITED -> tr("Inherits global mappings · save to create an override","Общие назначения · сохраните для создания профиля")
        else -> tr("Profile unreadable · global mappings used","Профиль повреждён · используются общие назначения")
    }
    private fun closeEditor(){
        if(draft?.encode()!=baseline && draft!=null){
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Discard unsaved changes?","Отменить несохранённые изменения?"))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok){_,_->forceBack()}.show()
        }else forceBack()
    }
    private fun inheritProfile(dir:File){
        PrismAlertDialog.Builder(requireContext()).setTitle(tr("Use global bindings?","Использовать общие назначения?"))
            .setMessage(tr("Remove this instance's profile and discard unsaved changes. Global mappings are unchanged.","Удалить профиль этой сборки и несохранённые изменения. Общие назначения не изменятся."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok){_,_->
                runCatching{InstanceGamepadProfile.inherit(dir)}.onSuccess{forceBack()}.onFailure{Tools.showError(requireContext(),it)}
            }.show()
    }
    override fun onBackPressed():Boolean {
        if(draft==null)return true
        closeEditor();return false
    }
    private lateinit var root:PrismWindow
    private lateinit var mapping:GamepadMapperAdapter
    private lateinit var list:RecyclerView
    private lateinit var devices:TextView
    private lateinit var inputStatus:TextView
    private lateinit var modeBar:LinearLayout
    private lateinit var remapper:RemapperManager
    private lateinit var probe:GamepadProbe
    private var deviceManager:InputManager?=null
    private var active=false
    private var inGame=false
    private var lastEventAt=0L
    private val ui get()=root.ui
    private fun tr(en:String,ru:String)=ui.tr(en,ru)

    override fun onCreateView(inflater:LayoutInflater,container:ViewGroup?,state:Bundle?):View {
        inGame=state?.getBoolean("game_mode")?:false
        @Suppress("DEPRECATION")
        val version=arguments?.getParcelable<Version>(ARG_INSTANCE)
        instanceDir=version?.getVersionPath()
        val dir=instanceDir
        if(dir!=null){
            val loaded=InstanceGamepadProfile.edit(dir)
            baseline=state?.getString("profile_baseline")?:loaded.encode()
            draft=state?.getString("profile_draft")?.let{runCatching{InstanceGamepadProfile.decode(it)}.getOrNull()}?:loaded
        }
        root=PrismWindow(requireContext(),"Prism Mobile",showNav=false,showActions=false){closeEditor()}
        root.heading(tr("Gamepad mappings","Назначение кнопок геймпада"),R.drawable.ic_menu_custom_controls)
        val header=ui.col()
        if(dir!=null){
            header.addView(ui.text(tr("Instance: ","Сборка: ")+dir.name,13,DesktopUi.TEXT,true))
            val profileRow=ui.row()
            profileLabel=ui.text(profileDescription(dir),12,DesktopUi.MUTED)
            profileRow.addView(profileLabel,LinearLayout.LayoutParams(0,-2,1f))
            profileRow.addView(ui.button(tr("Use global","Общие")){inheritProfile(dir)},LinearLayout.LayoutParams(-2,ui.dp(34)))
            header.addView(profileRow,LinearLayout.LayoutParams(-1,-2))
        }
        devices=ui.text("",13,DesktopUi.TEXT,true)
        inputStatus=ui.text(tr("Press a button or move a stick to test.","Нажмите кнопку или отклоните стик для проверки."),12,DesktopUi.MUTED)
        inputStatus.maxLines=2
        header.addView(devices,LinearLayout.LayoutParams(-1,-2))
        header.addView(inputStatus,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(4)})
        modeBar=ui.row()
        header.addView(modeBar,LinearLayout.LayoutParams(-1,-2).apply{topMargin=ui.dp(5)})
        root.installHeader(header)

        list=RecyclerView(requireContext()).apply{
            layoutManager=LinearLayoutManager(context)
            isFocusable=true;isFocusableInTouchMode=true;setBackgroundColor(DesktopUi.TABLE)
            itemAnimator=null
        }
        mapping=GamepadMapperAdapter(requireContext(),draft)
        mapping.setGrabState(inGame)
        list.adapter=mapping
        PrismSkin.apply(list)
        root.useView(list)

        val builder=RemapperView.Builder(null).remapA(true).remapB(true).remapX(true).remapY(true)
            .remapLeftJoystick(true).remapRightJoystick(true).remapStart(true).remapSelect(true)
            .remapLeftShoulder(true).remapRightShoulder(true).remapLeftTrigger(true).remapRightTrigger(true).remapDpad(true)
        remapper=RemapperManager(requireContext(),builder)
        probe=GamepadProbe(mapping.gameMap,{inGame}){ code,value ->
            // The input bar is throttled; button highlights update independently for every event.
            val now=android.os.SystemClock.uptimeMillis()
            if(now-lastEventAt>=80L || code>=KeyEvent.KEYCODE_BUTTON_A) {
                lastEventAt=now
                val axes=setOf(MotionEvent.AXIS_X,MotionEvent.AXIS_Y,MotionEvent.AXIS_Z,MotionEvent.AXIS_RZ,MotionEvent.AXIS_HAT_X,MotionEvent.AXIS_HAT_Y,MotionEvent.AXIS_LTRIGGER,MotionEvent.AXIS_RTRIGGER)
                val label=if(code in axes)MotionEvent.axisToString(code) else KeyEvent.keyCodeToString(code)
                inputStatus.text=tr("Input: ","Ввод: ")+label+"  "+String.format(Locale.ROOT,"%.2f",value)
            }
        }
        list.setOnKeyListener{_,_,event->
            if(!Gamepad.isGamepadEvent(event) || event.device==null)false
            else { remapper.handleKeyEventInput(requireContext(),event,probe);true }
        }
        list.setOnGenericMotionListener{_,event->
            if(!Gamepad.isGamepadEvent(event) || event.device==null)false
            else { remapper.handleMotionEventInput(requireContext(),event,probe);true }
        }
        renderModeBar()
        root.bottom({
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Controller help","Справка геймпада"))
                .setMessage(tr("Connect a USB or Bluetooth gamepad in Android. Select menu or gameplay bindings, expand a row to map up to four keys, and press Test input to highlight controller actions. Gamepad support uses the launcher input bridge and does not require a Minecraft controller mod.","Подключите USB- или Bluetooth-геймпад в Android. Выберите назначения для меню или игры, раскройте строку для назначения до четырёх клавиш и нажмите «Проверить ввод» для подсветки действий контроллера. Используется встроенный мост ввода лаунчера, мод Minecraft не требуется."))
                .setPositiveButton(android.R.string.ok,null).show()
        },if(dir==null)listOf(tr("Close","Закрыть") to {closeEditor()})
        else listOf(
            tr("Save profile","Сохранить профиль") to {
                runCatching{draft!!.save(dir)}.onSuccess{
                    baseline=draft!!.encode()
                    profileLabel?.text=profileDescription(dir)
                    Toast.makeText(requireContext(),tr("Profile saved","Профиль сохранён"),Toast.LENGTH_SHORT).show()
                }.onFailure{Tools.showError(requireContext(),it)}
            },
            tr("Close","Закрыть") to {closeEditor()}
        ))
        deviceManager=requireContext().getSystemService(Context.INPUT_SERVICE) as? InputManager
        updateDevices()
        list.requestFocus()
        return root
    }

    private fun renderModeBar(){
        modeBar.removeAllViews()
        fun add(label:String,selected:Boolean=false,action:()->Unit){
            modeBar.addView(ui.button(label,selected,action),LinearLayout.LayoutParams(0,ui.dp(38),1f).apply{marginEnd=ui.dp(3)})
        }
        add(tr("In menu","В меню"),!inGame){changeMode(false)}
        add(tr("In game","В игре"),inGame){changeMode(true)}
        add(tr("Test input","Проверить ввод")){list.requestFocus();updateDevices();inputStatus.text=tr("Waiting for controller input…","Ожидание ввода геймпада…")}
        add(tr("Reset","Сброс")) {
            PrismAlertDialog.Builder(requireContext()).setTitle(tr("Restore default bindings?","Вернуть стандартные назначения?"))
                .setMessage(tr("Only the selected mode will be reset.","Будет сброшен только выбранный режим."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok){_,_->runCatching{if(draft==null)GamepadMapStore.resetDefaults(inGame) else draft!!.reset(inGame);mapping.reloadRealMaps()}.onFailure{Tools.showError(requireContext(),it)}}
                .show()
        }
    }

    private fun changeMode(game:Boolean){
        probe.clear();inGame=game;mapping.setGrabState(game);renderModeBar();list.requestFocus()
    }

    private fun updateDevices(){
        if(!::devices.isInitialized)return
        val names=InputDevice.getDeviceIds().asSequence().mapNotNull{ id ->
            InputDevice.getDevice(id)?.takeIf{d-> !d.isVirtual && (d.supportsSource(InputDevice.SOURCE_GAMEPAD)||d.supportsSource(InputDevice.SOURCE_JOYSTICK))}?.name
        }.distinct().toList()
        devices.text=if(names.isEmpty())tr("No controller detected · connect USB or Bluetooth","Геймпад не обнаружен · подключите USB или Bluetooth")
            else tr("Connected: ","Подключено: ")+names.joinToString(", ")
        devices.setTextColor(if(names.isEmpty())DesktopUi.MUTED else DesktopUi.GREEN)
    }

    override fun onStart(){super.onStart();if(!active){deviceManager?.registerInputDeviceListener(this,null);active=true};updateDevices()}
    override fun onStop(){if(active){deviceManager?.unregisterInputDeviceListener(this);active=false};if(::probe.isInitialized)probe.clear();super.onStop()}
    override fun onInputDeviceAdded(deviceId:Int){updateDevices()}
    override fun onInputDeviceChanged(deviceId:Int){updateDevices()}
    override fun onInputDeviceRemoved(deviceId:Int){if(::probe.isInitialized)probe.clear();updateDevices()}
    override fun onSaveInstanceState(outState:Bundle){outState.putBoolean("game_mode",inGame);draft?.let{outState.putString("profile_draft",it.encode());outState.putString("profile_baseline",baseline)};super.onSaveInstanceState(outState)}
    override fun slideIn(animPlayer:AnimPlayer){}
    override fun slideOut(animPlayer:AnimPlayer){}
}
