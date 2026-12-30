package com.movtery.zalithlauncher.feature.server

import java.net.IDN
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

/** Pure address validation: host names, IPv4 and IPv6 literals; no DNS for host names. */
class ServerAddress private constructor(val host:String,val port:Int,val explicitPort:Boolean) {
    val external:String get()=if(explicitPort) "${if(host.contains(':')) "[$host]" else host}:$port"
        else if(host.contains(':')) "[$host]" else host
    val key:String get()="${host.lowercase(Locale.ROOT)}:$port"
    companion object {
        const val DEFAULT_PORT=25565
        fun parse(input:String):ServerAddress {
            val value=input.trim()
            require(value.length in 1..255 && value.none{it.isWhitespace()||it.isISOControl()}){"Invalid server address"}
            var host:String
            var port=DEFAULT_PORT
            var explicit=false
            fun parsePort(raw:String):Int {
                require(raw.isNotEmpty() && raw.all{it in '0'..'9'}){"Invalid port"}
                return (raw.toIntOrNull()?:0).also{require(it in 1..65535){"Invalid port"}}
            }
            if(value.startsWith("[")) {
                val end=value.indexOf(']')
                require(end>1){"Invalid IPv6 address"}
                host=value.substring(1,end)
                require(host.contains(':')){"Invalid IPv6 address"}
                val tail=value.substring(end+1)
                if(tail.isNotEmpty()){
                    require(tail.startsWith(":")){"Invalid port"}
                    port=parsePort(tail.drop(1));explicit=true
                }
            }else if(value.count{it==':'}==1){
                host=value.substringBefore(':')
                port=parsePort(value.substringAfter(':'));explicit=true
            }else host=value
            if(host.contains(':')){
                require(host.all{it in "0123456789abcdefABCDEF:."}){"Invalid IPv6 address"}
                // A colon makes this a numeric literal; InetAddress does not resolve a DNS name here.
                require(runCatching{InetAddress.getByName(host) is Inet6Address}.getOrDefault(false)){"Invalid IPv6 address"}
                host=host.lowercase(Locale.ROOT)
            }else{
                host=IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT).removeSuffix(".")
                require(host.length in 1..253 && host.split('.').all{it.isNotEmpty()&&it.length<=63&&!it.startsWith('-')&&!it.endsWith('-')}){"Invalid host"}
                require(host.all{it in "abcdefghijklmnopqrstuvwxyz0123456789.-"}){"Invalid host"}
            }
            return ServerAddress(host,port,explicit)
        }
    }
}

/** Mojang removed --server / --port in snapshot 23w14a; unknown versions fail closed.
 * https://www.minecraft.net/en-us/article/minecraft-snapshot-23w14a
 */
object ServerLaunchArgs {
    enum class Mode { LEGACY, QUICK_PLAY }
    fun mode(base:String?):Mode? {
        val version=base?:return null
        Regex("""^(\d+)w(\d+)[a-z]$""").matchEntire(version)?.let{
            val year=it.groupValues[1].toIntOrNull()?:return null
            val week=it.groupValues[2].toIntOrNull()?:return null
            return if(year>23||year==23&&week>=14) Mode.QUICK_PLAY
            else if(year>=14||year==13&&week>=36)Mode.LEGACY else null
        }
        val release=Regex("""^(\d+)\.(\d+)(?:\.(\d+))?(?:[- ].*)?$""").matchEntire(version)?:return null
        val first=release.groupValues[1].toIntOrNull()?:return null
        val second=release.groupValues[2].toIntOrNull()?:return null
        return when {
            first==1&&second>=20 -> Mode.QUICK_PLAY
            first>=26&&first<=99 -> Mode.QUICK_PLAY
            first==1&&(second>7||second==7&&((release.groupValues[3].toIntOrNull()?:0)>=2)) -> Mode.LEGACY
            else -> null
        }
    }
    fun arguments(base:String?,address:String):List<String>{
        val parsed=ServerAddress.parse(address)
        return when(mode(base)){
            Mode.QUICK_PLAY->listOf("--quickPlayMultiplayer",parsed.external)
            Mode.LEGACY->listOf("--server",parsed.host,"--port",parsed.port.toString())
            null->throw IllegalArgumentException("Unverified Minecraft version for direct server launch")
        }
    }
}
