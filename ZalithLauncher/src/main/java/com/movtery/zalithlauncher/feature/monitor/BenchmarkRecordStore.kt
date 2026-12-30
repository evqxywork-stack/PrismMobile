package com.movtery.zalithlauncher.feature.monitor

import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.nio.file.Files

/** Latest successful, terrain-confirmed result only, stored with that instance, not uploaded. */
class BenchmarkRecordStore(private val directory: File) {
    data class Record(val savedAt: Long, val result: BenchmarkRun.Result)
    private val file get() = AtomicFile(File(directory, "PrismBenchmark.json"))

    fun save(result: BenchmarkRun.Result, now: Long = System.currentTimeMillis()): Boolean = runCatching {
        require(safeFile(directory, "PrismBenchmark.json"))
        if (!directory.exists() && !directory.mkdirs()) return false
        val json = encode(Record(now,result))
        val atomic=file
        val stream=atomic.startWrite()
        try {
            stream.write(json.toString().toByteArray(Charsets.UTF_8));atomic.finishWrite(stream)
        } catch(e: Exception) { atomic.failWrite(stream);throw e }
        true
    }.getOrDefault(false)

    fun read(): Record? = runCatching {
        require(safeFile(directory,"PrismBenchmark.json"))
        val raw=file.openRead().use {
            val bytes=ByteArray(8193)
            var size=0
            while(size<bytes.size){
                val n=it.read(bytes,size,bytes.size-size)
                if(n<0)break
                if(n==0)continue
                size+=n
            }
            if(size>8192)error("oversize")
            String(bytes,0,size,Charsets.UTF_8)
        }
        decode(JSONObject(raw))
    }.getOrNull()

    companion object {
        // Metadata and AtomicFile staging paths must not redirect a game/instance file elsewhere.
        internal fun safeFile(directory: File, name: String): Boolean =
            !Files.isSymbolicLink(directory.toPath()) &&
            directory.parentFile?.let{!Files.isSymbolicLink(it.toPath())} == true &&
            listOf(name,"$name.new","$name.bak").none { Files.isSymbolicLink(File(directory,it).toPath()) }

        internal fun encode(record: Record): JSONObject {
            val result=record.result
            val c=result.context
            return JSONObject().put("schema",1).put("savedAt",record.savedAt).put("terrainConfirmedByUser",true)
                .put("source",result.source.name).put("frames",result.frames).put("intervals",result.intervals)
                .put("durationSeconds",60).put("fps",result.observedFps).put("medianMs",result.medianMs).put("p95Ms",result.p95Ms)
                .put("renderer",c.renderer).put("driver",c.driver).put("backendPlan",c.backendPlan)
                .put("width",c.renderWidth).put("height",c.renderHeight).put("profile",c.profile)
                .put("profileRevision",c.profileRevision)
                .apply { result.lowOnePercentFps?.let { put("lowOnePercentFps",it) } }
        }

        internal fun decode(j: JSONObject): Record {
            require(j.getInt("schema")==1&&j.getBoolean("terrainConfirmedByUser")&&j.getInt("durationSeconds")==60)
            val source=FrameTelemetry.Source.valueOf(j.getString("source"))
            val frames=j.getInt("frames");val intervals=j.getInt("intervals")
            val fps=j.getDouble("fps");val median=j.getDouble("medianMs");val p95=j.getDouble("p95Ms")
            require(source!=FrameTelemetry.Source.UNAVAILABLE&&frames in 30..200000&&intervals in 29 until frames&&
                fps.isFinite()&&fps>0&&kotlin.math.abs(fps-frames/60.0)<0.001&&median.isFinite()&&median>0&&p95.isFinite()&&p95>=median)
            fun safe(key:String)=j.getString(key).take(100).filter{!it.isISOControl()}
            val revision=j.optString("profileRevision","").take(100).filter{!it.isISOControl()}
            val ctx=BenchmarkRun.Context(safe("renderer"),safe("driver"),safe("backendPlan"),j.getInt("width"),j.getInt("height"),safe("profile"),revision)
            require(ctx.renderWidth in 1..8192&&ctx.renderHeight in 1..8192)
            val low = if (j.has("lowOnePercentFps")) j.getDouble("lowOnePercentFps").also {
                require(it.isFinite() && it>0 && it<=1000.0/median+0.001)
            } else null
            return Record(j.getLong("savedAt"),BenchmarkRun.Result(source,frames,intervals,fps,median,p95,ctx,low))
        }
    }
}
