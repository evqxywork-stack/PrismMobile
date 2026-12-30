package com.movtery.zalithlauncher.feature.performance

import android.util.AtomicFile
import com.movtery.zalithlauncher.feature.monitor.BenchmarkRecordStore
import com.movtery.zalithlauncher.feature.monitor.FrameTelemetry
import org.json.JSONObject
import java.io.File

/** Per-instance explicit experiment. Results are copied only from completed real benchmarks. */
class GameBoosterStore(private val directory: File) {
    data class Profile(val mode:String,val encodedPlan:String) {
        fun decode()=SmartPerformanceAdvisor.Plan.decode(encodedPlan)?.takeIf{it.mode.id==mode}
        fun valid()=mode in (PerformancePreset.Mode.entries.map{it.id}+"")&&encodedPlan.length<=512&&
            (mode.isNotBlank()&&mode!="off"||encodedPlan.isBlank())
    }
    data class Applied(val previous:Profile,val target:Profile,val appliedAt:Long)
    data class Session(val baseline:BenchmarkRecordStore.Record,val applied:Applied?=null,
                       val after:BenchmarkRecordStore.Record?=null)
    enum class Reject { NO_PROFILE, NO_FRESH_RUN, WRONG_PROFILE, TIMING_SOURCE_CHANGED, GRAPHICS_PATH_CHANGED, NO_USABLE_DATA }
    data class Delta(val fpsChange:Double,val fpsPercent:Double,val p95Change:Double,val resolutionChanged:Boolean)
    private val name="PrismBooster.json"
    private val file get()=AtomicFile(File(directory,name))

    companion object {
        fun rejection(session:Session,latest:BenchmarkRecordStore.Record?):Reject?{
            val applied=session.applied?:return Reject.NO_PROFILE
            val run=latest?:return Reject.NO_FRESH_RUN
            if(run.savedAt<=session.baseline.savedAt||run.savedAt<applied.appliedAt)return Reject.NO_FRESH_RUN
            val expected=applied.target.decode()?:return Reject.WRONG_PROFILE
            val a=session.baseline.result;val b=run.result
            if(b.context.profile!=expected.mode.id||b.context.profileRevision!=expected.revision)return Reject.WRONG_PROFILE
            if(a.source==FrameTelemetry.Source.UNAVAILABLE||b.source==FrameTelemetry.Source.UNAVAILABLE||
                !a.observedFps.isFinite()||!b.observedFps.isFinite()||a.observedFps<=0||b.observedFps<=0||
                !a.p95Ms.isFinite()||!b.p95Ms.isFinite()||a.p95Ms<=0||b.p95Ms<=0)return Reject.NO_USABLE_DATA
            if(a.source!=b.source)return Reject.TIMING_SOURCE_CHANGED
            val ac=a.context;val bc=b.context
            if(listOf(ac.renderer,ac.driver,ac.backendPlan).any{it.isBlank()||it.equals("Unknown",true)}||
                ac.renderer!=bc.renderer||ac.driver!=bc.driver||ac.backendPlan!=bc.backendPlan)return Reject.GRAPHICS_PATH_CHANGED
            return null
        }
        fun delta(session:Session):Delta? {
            val after=session.after?:return null
            if(rejection(session,after)!=null)return null
            val a=session.baseline.result;val b=after.result
            val difference=b.observedFps-a.observedFps
            return Delta(difference,100*difference/a.observedFps,b.p95Ms-a.p95Ms,
                a.context.renderWidth!=b.context.renderWidth||a.context.renderHeight!=b.context.renderHeight)
        }
    }
    private fun readProfile(j:JSONObject):Profile=Profile(j.getString("mode"),j.getString("plan")).also{require(it.valid())}
    private fun encodeProfile(p:Profile)=JSONObject().put("mode",p.mode).put("plan",p.encodedPlan)
    private fun valid(s:Session):Boolean = s.baseline.savedAt>0 && (s.applied?.let{
        it.previous.valid()&&it.target.valid()&&it.target.decode()!=null&&it.appliedAt>=s.baseline.savedAt&&it.appliedAt>0
    }?: (s.after==null)) && (s.after?.let{rejection(s,it)==null}?:true)

    fun read():Session?=runCatching{
        require(BenchmarkRecordStore.safeFile(directory,name))
        val raw=file.openRead().use {
            val bytes=ByteArray(32769);var size=0
            while(size<bytes.size){val n=it.read(bytes,size,bytes.size-size);if(n<0)break;if(n>0)size+=n}
            require(size<=32768)
            String(bytes,0,size,Charsets.UTF_8)
        }
        val j=JSONObject(raw);require(j.getInt("schema")==1)
        val baseline=BenchmarkRecordStore.decode(j.getJSONObject("baseline"))
        val applied=j.optJSONObject("applied")?.let{Applied(readProfile(it.getJSONObject("previous")),readProfile(it.getJSONObject("target")),it.getLong("appliedAt"))}
        val after=j.optJSONObject("after")?.let{BenchmarkRecordStore.decode(it)}
        Session(baseline,applied,after).also{require(valid(it))}
    }.getOrNull()

    fun save(session:Session):Boolean=runCatching{
        require(BenchmarkRecordStore.safeFile(directory,name)&&valid(session))
        if(!directory.isDirectory&&!directory.mkdirs())return false
        val j=JSONObject().put("schema",1).put("baseline",BenchmarkRecordStore.encode(session.baseline))
        session.applied?.let{j.put("applied",JSONObject().put("previous",encodeProfile(it.previous)).put("target",encodeProfile(it.target)).put("appliedAt",it.appliedAt))}
        session.after?.let{j.put("after",BenchmarkRecordStore.encode(it))}
        val atomic=file;val out=atomic.startWrite()
        try{out.write(j.toString().toByteArray(Charsets.UTF_8));atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
        read()==session
    }.getOrDefault(false)
}
