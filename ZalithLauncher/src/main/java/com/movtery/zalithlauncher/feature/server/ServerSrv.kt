package com.movtery.zalithlauncher.feature.server

import android.net.DnsResolver
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** Resolve standard DNS SRV records via Android's configured DNS, never a hard-coded service. */
object ServerSrv {
    fun resolve(address:ServerAddress):ServerStatus.Endpoint? =
        if(Build.VERSION.SDK_INT>=29&&!address.explicitPort&&!address.host.contains(':')&&
           address.host.any{it.isLetter()}) query(address.host) else null
    @RequiresApi(29)
    private fun query(host:String):ServerStatus.Endpoint?{
        val signal=CancellationSignal()
        val latch=CountDownLatch(1)
        var endpoint:ServerStatus.Endpoint?=null
        try {
            DnsResolver.getInstance().rawQuery(null,"_minecraft._tcp.$host",1,33,0,Executor{it.run()},signal,
                object:DnsResolver.Callback<ByteArray> {
                    override fun onAnswer(answer:ByteArray,rcode:Int){
                        if(rcode==0)endpoint=runCatching{parse(answer)}.getOrNull()
                        latch.countDown()
                    }
                    override fun onError(error:DnsResolver.DnsException){latch.countDown()}
                })
            return if(latch.await(1800,TimeUnit.MILLISECONDS))endpoint else null
        }finally{signal.cancel()}
    }
    internal fun parse(packet:ByteArray):ServerStatus.Endpoint? {
        require(packet.size in 12..65535)
        fun u8(i:Int):Int=packet[i].toInt() and 255
        fun u16(i:Int):Int=(u8(i) shl 8) or u8(i+1)
        // Skip DNS compression pointers safely, including cycles. Return parsed labels + consumed bytes.
        fun name(start:Int):Pair<String,Int>{
            val labels=mutableListOf<String>()
            val visited=mutableSetOf<Int>()
            var position=start;var end=-1
            repeat(128){
                if(!visited.add(position))throw IOException("DNS compression loop")
                val n=u8(position)
                when{
                    n==0->return labels.joinToString(".") to (if(end<0)position+1 else end)
                    n and 0xc0 == 0xc0->{
                        if(end<0)end=position+2
                        position=((n and 0x3f) shl 8) or u8(position+1)
                    }
                    n in 1..63->{
                        val label=String(packet,position+1,n,Charsets.US_ASCII)
                        if(label.any{it.code !in 33..126})throw IOException("Invalid DNS name")
                        labels+=label;position+=n+1
                    }
                    else->throw IOException("Invalid DNS label")
                }
            }
            throw IOException("DNS name exceeds limit")
        }
        val flags=u16(2);if(flags and 0x8000==0||flags and 0x0200!=0||flags and 15!=0)return null
        val questions=u16(4);val answers=u16(6)
        if(questions !in 1..4||answers>256)return null
        var position=12
        repeat(questions){position=name(position).second+4}
        data class Candidate(val priority:Int,val weight:Int,val endpoint:ServerStatus.Endpoint)
        val candidates=mutableListOf<Candidate>()
        repeat(answers){
            position=name(position).second
            val type=u16(position);val clazz=u16(position+2);val len=u16(position+8)
            val start=position+10
            val end=start+len
            if(end>packet.size)throw IOException("Invalid DNS response")
            if(type==33&&clazz==1&&len>=7){
                val priority=u16(start);val weight=u16(start+2);val port=u16(start+4)
                val (target,consumed)=name(start+6)
                if(target.isNotBlank()&&consumed==end&&port in 1..65535){
                    val parsed=runCatching{ServerAddress.parse("$target:$port")}.getOrNull()
                    if(parsed!=null)candidates+=Candidate(priority,weight,ServerStatus.Endpoint(parsed.host,parsed.port))
                }
            }
            position=end
        }
        val priority=candidates.minOfOrNull{it.priority}?:return null
        val best=candidates.filter{it.priority==priority}
        val total=best.sumOf{it.weight}
        if(total==0)return best.first().endpoint
        var weight=kotlin.random.Random.nextInt(total)
        for(c in best){weight-=c.weight;if(weight<0)return c.endpoint}
        return null
    }
}
