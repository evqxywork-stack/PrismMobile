package com.movtery.zalithlauncher.feature.recording

import kotlin.math.roundToInt

internal data class RecordingMode(val size: RecordingSize, val fps: Int) {
    val pixels get() = size.width.toLong() * size.height

    companion object {
        const val MAX_FPS = 120
        private val rates = listOf(120, 90, 60, 30, 24, 15)
        private val pixelLimits = listOf(RecordingSize.MAX_PIXELS, 1280L * 720, 960L * 540, 640L * 360)

        fun normalize(requested: Int): Int = rates.firstOrNull { it <= requested } ?: 15

        /** Honor target FPS first, then maximize source resolution. Never exceed the request. */
        fun candidates(width: Int, height: Int, requested: Int, alignW: Int, alignH: Int,
                       supported: (RecordingMode) -> Boolean): List<RecordingMode> {
            val sizes = pixelLimits.map { RecordingSize.fromRender(width, height, alignW, alignH, it) }.distinct()
            return rates.filter { it <= normalize(requested) }.flatMap { fps ->
                sizes.map { RecordingMode(it, fps) }
            }.filter(supported)
        }

        /** Based on actual muxed timestamps, not the requested nominal encoder frame rate. */
        fun measuredFps(samples: Int, firstPtsUs: Long, lastPtsUs: Long): Int =
            if (samples < 2 || lastPtsUs <= firstPtsUs) 0
            else ((samples - 1) * 1_000_000.0 / (lastPtsUs - firstPtsUs)).roundToInt()
    }
}

/** Nanosecond, fixed-origin cadence; late ticks drop missed slots rather than bunching frames. */
internal class FramePacer(private val fps: Int, private val origin: Long) {
    init { require(fps in 1..120) }
    var nextDueNs: Long = origin
        private set

    fun delayMillis(now: Long): Long {
        val remaining = (nextDueNs - now).coerceAtLeast(0)
        return (remaining + 999_999L) / 1_000_000L
    }

    /** Return false for an early tick. Otherwise advance to the next future slot. */
    fun advance(now: Long): Boolean {
        if (now < nextDueNs) return false
        val elapsed = (now - origin).coerceAtLeast(0)
        val index = elapsed / 1_000_000_000L * fps +
            (elapsed % 1_000_000_000L) * fps / 1_000_000_000L + 1
        val offset = index / fps * 1_000_000_000L +
            ((index % fps) * 1_000_000_000L + fps - 1) / fps
        nextDueNs = origin + offset
        return true
    }
}
