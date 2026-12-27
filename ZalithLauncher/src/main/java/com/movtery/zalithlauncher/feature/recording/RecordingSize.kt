package com.movtery.zalithlauncher.feature.recording

import kotlin.math.min
import kotlin.math.sqrt

/** Bounded game-only video size; never allocate a bitmap the size of an arbitrary render target. */
internal data class RecordingSize(val width: Int, val height: Int) {
    companion object {
        const val MAX_PIXELS = 1920L * 1080L
        fun fromRender(width: Int, height: Int, alignmentW: Int = 2, alignmentH: Int = 2,
                       limit: Long = MAX_PIXELS): RecordingSize {
            require(width > 0 && height > 0 && alignmentW > 0 && alignmentH > 0 && limit > 0)
            val scale = min(1.0, min(1920.0 / maxOf(width, height),
                sqrt(limit.toDouble() / (width.toLong() * height))))
            fun align(v: Double, a: Int) = ((v.toInt() / a) * a).coerceAtLeast(a)
            return RecordingSize(align(width * scale, alignmentW), align(height * scale, alignmentH))
        }
    }
}
