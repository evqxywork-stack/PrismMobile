package com.movtery.zalithlauncher.feature.diagnostics

import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import com.movtery.zalithlauncher.R
import net.kdt.pojavlaunch.LwjglGlfwKeycode.GLFW_KEY_F3
import net.kdt.pojavlaunch.LwjglGlfwKeycode.GLFW_KEY_T
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.util.function.BooleanSupplier

/**
 * Explicit vanilla reload command. The launcher never edits resources, options,
 * fonts, Minecraft jars, or mod files. F3+T is the game's default reload shortcut.
 * Keep the chord held across the GLFW input queue; release in reverse order.
 */
class ResourceReloadShortcut(
    private val action: View,
    private val optionsFile: File,
    private val closeDrawer: Runnable,
    private val gameReady: BooleanSupplier,
    private val sender: KeySender,
    private val handler: Handler = Handler(Looper.getMainLooper())
) {
    fun interface KeySender { fun send(key: Int, down: Boolean) }
    enum class Bindings { DEFAULT, REMAPPED, UNREADABLE }

    private var running = false
    private var modifierDown = false
    private var reloadDown = false
    private val release = Runnable { cancel() }
    private val press = Runnable {
        if (!gameReady.asBoolean) {
            cancel()
            notify(R.string.prism_reload_resources_unavailable)
        } else {
            // The input bridge updates GLFW's native key state immediately, but
            // the consumer drains events on later frames. Do not send all four
            // events in one tick or F3 may look released when T is processed.
            try {
                modifierDown = true
                sender.send(GLFW_KEY_F3.toInt(), true)
                reloadDown = true
                sender.send(GLFW_KEY_T.toInt(), true)
                handler.postDelayed(release, HOLD_MS)
            }catch(_:RuntimeException){
                cancel()
                notify(R.string.prism_reload_resources_unavailable)
            }
        }
    }

    init { action.setOnClickListener { request() } }

    fun request(): Boolean {
        if(running) return false
        if(!gameReady.asBoolean){notify(R.string.prism_reload_resources_unavailable);return false}
        when(checkBindings(optionsFile)){
            Bindings.REMAPPED->{notify(R.string.prism_reload_resources_remapped);return false}
            Bindings.UNREADABLE->{notify(R.string.prism_reload_resources_unreadable);return false}
            Bindings.DEFAULT->{}
        }
        running = true
        closeDrawer.run()
        handler.postDelayed(press, AFTER_CLOSE_MS)
        return true
    }

    /** Cancel before the game loses focus or its native surface is destroyed. */
    fun cancel() {
        handler.removeCallbacks(press)
        handler.removeCallbacks(release)
        if(reloadDown){
            reloadDown = false
            runCatching { sender.send(GLFW_KEY_T.toInt(), false) }
        }
        if(modifierDown){
            modifierDown = false
            runCatching { sender.send(GLFW_KEY_F3.toInt(), false) }
        }
        running = false
    }

    private fun notify(resource:Int){Toast.makeText(action.context,resource,Toast.LENGTH_SHORT).show()}

    companion object {
        const val AFTER_CLOSE_MS = 140L
        const val HOLD_MS = 450L

        // Verified against vanilla 26.3 and 26.4.1 Options/KeyMapping.saveString.
        // On older versions the debug shortcuts are fixed and these keys do not exist.
        private const val MODIFIER_OPTION = "key_key.debug.modifier"
        private const val RELOAD_OPTION = "key_key.debug.reloadResourcePacks"

        @JvmStatic fun checkBindings(file:File):Bindings {
            if(!file.exists())return Bindings.DEFAULT
            if(!file.isFile || file.length()>2*1024*1024)return Bindings.UNREADABLE
            var modifier="key.keyboard.f3"
            var reload="key.keyboard.t"
            try{
                file.useLines{lines->lines.forEach{line->
                    val split=line.indexOf(':')
                    if(split>0){
                        val key=line.substring(0,split)
                        val value=line.substring(split+1).trim()
                        when(key){
                            MODIFIER_OPTION->modifier=value
                            RELOAD_OPTION->reload=value
                        }
                    }
                }}
            }catch(_:Exception){return Bindings.UNREADABLE}
            return if(modifier=="key.keyboard.f3"&&reload=="key.keyboard.t") Bindings.DEFAULT else Bindings.REMAPPED
        }

        @JvmStatic fun attach(action:View,optionsFile:File,closeDrawer:Runnable,gameReady:BooleanSupplier):ResourceReloadShortcut {
            return ResourceReloadShortcut(action,optionsFile,closeDrawer,gameReady,
                KeySender{key,down->CallbackBridge.sendKeyPress(key,CallbackBridge.getCurrentMods(),down)})
        }
    }
}
