package com.movtery.zalithlauncher.feature.graphics

import android.content.Context
import android.util.AtomicFile
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.movtery.zalithlauncher.feature.graphics.CompatibilityAdvisor.Overrides
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import net.kdt.pojavlaunch.progresskeeper.ProgressKeeper
import net.kdt.pojavlaunch.services.GameService
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Only these three launcher profile keys are edited. Minecraft options/worlds and global settings are not touched. */
object CompatibilityOverrides {
    data class History(val before:Overrides,val after:Overrides)
    private const val PREFS="prism_compatibility_wizard"
    private const val MAX_CONFIG=256*1024L
    private fun prefs(context:Context)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    private fun key(version:Version)=MessageDigest.getInstance("SHA-256")
        .digest(version.getVersionPath().absolutePath.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt()and 255)}
    fun history(context:Context,version:Version):History?=runCatching {
        val raw=prefs(context).getString(key(version),null)?:return null
        if(raw.length>MAX_CONFIG)return null
        val obj=JsonParser.parseString(raw).asJsonObject
        History(read(obj.getAsJsonObject("before")),read(obj.getAsJsonObject("after")))
    }.getOrNull()
    internal fun read(json:JsonObject)=Overrides(value(json,"javaDir"),value(json,"renderer"),value(json,"driver"))
    private fun value(json:JsonObject,key:String):String=if(json.has(key)&&!json.get(key).isJsonNull)json.get(key).asString else ""
    internal fun patch(json:JsonObject,expected:Overrides,replacement:Overrides):JsonObject? {
        if(read(json)!=expected)return null
        return json.deepCopy().apply {
            addProperty("javaDir",replacement.java)
            addProperty("renderer",replacement.renderer)
            addProperty("driver",replacement.driver)
        }
    }
    private fun encode(override:Overrides)=JsonObject().apply {
        addProperty("javaDir",override.java);addProperty("renderer",override.renderer);addProperty("driver",override.driver)
    }
    private fun record(context:Context,version:Version,entry:History?):Boolean {
        val edit=prefs(context).edit()
        if(entry==null)edit.remove(key(version))
        else edit.putString(key(version),JsonObject().apply { add("before",encode(entry.before));add("after",encode(entry.after)) }.toString())
        return edit.commit()
    }

    private fun file(version:Version):File?=runCatching{
        val home=File(version.getVersionsFolder())
        val instance=version.getVersionPath()
        val internal=VersionsManager.getZalithVersionPath(version)
        val target=File(internal,"VersionConfig.json")
        if(!version.isValid()||!home.isDirectory||!instance.isDirectory||!internal.isDirectory||
            instance.canonicalFile.parentFile!=home.canonicalFile||
            internal.canonicalFile.parentFile!=instance.canonicalFile||
            listOf(home,instance,internal,target,File(target.path+".bak"),File(target.path+".new")).any { Files.isSymbolicLink(it.toPath()) }||
            !target.isFile||target.length()>MAX_CONFIG)return null
        target
    }.getOrNull()

    fun canMutate(version:Version)=file(version)!=null && !GameService.isActive() && !ProgressKeeper.hasOngoingTasks() && VersionsManager.canRefresh()

    @Synchronized fun apply(context:Context,version:Version,advice:CompatibilityAdvisor.Advice):Boolean {
        if(!advice.canApply()||advice.input.stored!=Overrides.from(version)||
            advice.input.effectiveRenderer!=version.getRenderer()||advice.input.effectiveDriver!=version.getDriver())return false
        val previous=history(context,version)
        val entry=History(advice.input.stored,advice.proposed)
        if(!canMutate(version)||!record(context,version,entry))return false
        if(write(version,entry.before,entry.after))return true
        // Discard the unused journal entry after a failed transaction; the old config remains intact.
        record(context,version,previous)
        return false
    }

    @Synchronized fun rollback(context:Context,version:Version):Boolean {
        val entry=history(context,version)?:return false
        if(!canMutate(version)||Overrides.from(version)!=entry.after)return false
        if(!write(version,entry.after,entry.before))return false
        // If a preferences write fails, the current values no longer match the after state and further rollback cannot run.
        record(context,version,null)
        return true
    }

    private fun write(version:Version,before:Overrides,after:Overrides):Boolean=runCatching{
        if(!canMutate(version)||Overrides.from(version)!=before)return false
        val target=file(version)?:return false
        val atomic=AtomicFile(target)
        val old=atomic.readFully()
        if(old.size>MAX_CONFIG)return false
        val edited=patch(JsonParser.parseString(old.toString(Charsets.UTF_8)).asJsonObject,before,after)?:return false
        // Reading/writing only the expected JSON object preserves unrelated and unknown fields.
        val next=edited.toString().toByteArray(Charsets.UTF_8)
        if(next.size>MAX_CONFIG)return false
        val stream=atomic.startWrite()
        try {
            stream.write(next)
            atomic.finishWrite(stream)
        }catch(e:Exception) {
            atomic.failWrite(stream)
            throw e
        }
        // Verify bytes before updating the selected in-memory profile.
        if(!atomic.readFully().contentEquals(next))return false
        version.getVersionConfig().apply { setJavaDir(after.java);setRenderer(after.renderer);setDriver(after.driver) }
        true
    }.getOrDefault(false)
}
