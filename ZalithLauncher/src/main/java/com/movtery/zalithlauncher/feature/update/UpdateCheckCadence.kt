package com.movtery.zalithlauncher.feature.update

/** The normal 12h interval applies only to a successful manifest check. */
object UpdateCheckCadence {
    const val NORMAL_MS=12*60*60*1000L
    const val FAILURE_MS=5*60*1000L
    fun due(now:Long,lastSuccess:Long,lastFailure:Long):Boolean {
        val recent=maxOf(lastSuccess,lastFailure)
        if(recent<=0 || now<recent)return true
        val interval=if(lastFailure>=lastSuccess)FAILURE_MS else NORMAL_MS
        return now-recent>=interval
    }
}
