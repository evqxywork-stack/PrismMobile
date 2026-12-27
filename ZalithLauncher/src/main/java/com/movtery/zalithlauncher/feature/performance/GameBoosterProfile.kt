package com.movtery.zalithlauncher.feature.performance

import android.util.AtomicFile
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.version.Version
import com.movtery.zalithlauncher.feature.version.VersionsManager
import net.kdt.pojavlaunch.Tools
import org.json.JSONObject
import java.io.File

/** Writes only the per-instance graphics preference. No game files or options are edited here. */
object GameBoosterProfile {
    fun current(version:Version):GameBoosterStore.Profile {
        val config=version.getVersionConfig();val mode=config.getGraphicsProfile()
        return GameBoosterStore.Profile(mode,if(mode.isBlank()||mode=="off")"" else config.getGraphicsPlan())
    }
    fun replace(version:Version,expected:GameBoosterStore.Profile,target:GameBoosterStore.Profile):Boolean=runCatching{
        require(version.isValid()&&version.isIsolation()&&current(version)==expected&&expected.valid()&&target.valid())
        val dir=VersionsManager.getZalithVersionPath(version)
        val name="VersionConfig.json"
        require(BenchmarkRecordStore.safeFile(dir,name))
        val file=File(dir,name)
        if(!dir.isDirectory&&!dir.mkdirs())return false
        val atomic=AtomicFile(file)
        val j=if(file.exists()||File(dir,"$name.bak").exists()) {
            require(file.length()<=131072)
            val data=atomic.openRead().use{stream->
                val bytes=ByteArray(131073);var size=0
                while(size<bytes.size){val n=stream.read(bytes,size,bytes.size-size);if(n<0)break;if(n>0)size+=n}
                require(size<=131072);String(bytes,0,size,Charsets.UTF_8)
            }
            JSONObject(data).also{
                val mode=it.optString("graphicsProfile","")
                val old=GameBoosterStore.Profile(mode,if(mode.isBlank()||mode=="off")"" else it.optString("graphicsPlan",""))
                // Reject concurrent changes, including changes to unrelated settings that might be lost.
                require(old==expected)
                val onDisk=Tools.GLOBAL_GSON.fromJson(data,com.movtery.zalithlauncher.feature.version.VersionConfig::class.java)
                require(!version.getVersionConfig().checkDifferent(onDisk))
            }
        }else JSONObject(Tools.GLOBAL_GSON.toJson(version.getVersionConfig()))
        j.put("graphicsProfile",target.mode).put("graphicsPlan",target.encodedPlan)
        val bytes=j.toString().toByteArray(Charsets.UTF_8)
        val out=atomic.startWrite()
        try{out.write(bytes);atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
        require(file.length()==bytes.size.toLong()&&atomic.openRead().use{it.readBytes()}.contentEquals(bytes))
        version.getVersionConfig().setGraphicsProfile(target.mode,target.encodedPlan)
        true
    }.getOrDefault(false)
}
