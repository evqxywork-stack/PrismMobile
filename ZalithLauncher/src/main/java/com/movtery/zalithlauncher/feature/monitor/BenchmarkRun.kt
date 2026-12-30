package com.movtery.zalithlauncher.feature.monitor

import kotlin.math.ceil

/** Collects each real new ring timestamp once; missing or changed observations invalidate a run. */
class BenchmarkRun(private val context: Context, private val startedAt: Long) {
    data class Context(
        val renderer: String, val driver: String, val backendPlan: String,
        val renderWidth: Int, val renderHeight: Int, val profile: String,
        val profileRevision: String = ""
    )
    data class Result(
        val source: FrameTelemetry.Source, val frames: Int, val intervals: Int,
        val observedFps: Double, val medianMs: Double, val p95Ms: Double,
        val context: Context,
        val lowOnePercentFps: Double? = null
    )
    enum class Reason { CONDITIONS_CHANGED, SOURCE_CHANGED, UNAVAILABLE, INCOMPLETE, INSUFFICIENT }
    sealed class State {
        data class Warmup(val secondsLeft: Int): State()
        data class Running(val secondsLeft: Int): State()
        data class Completed(val result: Result): State()
        data class Failed(val reason: Reason): State()
    }

    private var state: State = State.Warmup(5)
    private var source: FrameTelemetry.Source? = null
    private var begin = 0L
    private var previous: FrameTelemetry.Sample? = null
    private var lastTimestamp = 0L
    private var lastInWindow = 0L
    private var frames = 0
    private val intervals = ArrayList<Long>()

    fun update(sample: FrameTelemetry.Sample, current: Context): State {
        if (state is State.Completed || state is State.Failed) return state
        fun fail(reason: Reason): State = State.Failed(reason).also { state = it }
        if (current != context || context.renderWidth <= 0 || context.renderHeight <= 0) return fail(Reason.CONDITIONS_CHANGED)
        val now = sample.sampledAt
        val prev = previous
        if (now < startedAt || (prev != null && now <= prev.sampledAt)) return fail(Reason.INCOMPLETE)
        if (source != null && sample.source != source) return fail(Reason.SOURCE_CHANGED)
        if (sample.source != FrameTelemetry.Source.UNAVAILABLE) {
            source = sample.source
            if (sample.count <= 0 || sample.nanos.isEmpty() || sample.nanos.size > sample.count ||
                sample.nanos.last() > now || sample.nanos.any { it <= 0 } ||
                (1 until sample.nanos.size).any { sample.nanos[it] <= sample.nanos[it - 1] })
                return fail(Reason.INCOMPLETE)
            if (prev != null && prev.source == sample.source && sample.count < prev.count)
                return fail(Reason.INCOMPLETE)
        }
        if (begin == 0L) {
            previous = sample
            val elapsed = now - startedAt
            if (elapsed < WARMUP_NS) return State.Warmup(seconds(WARMUP_NS - elapsed)).also { state = it }
            if (source == null || now - sample.nanos.last() > STALE_NS) return fail(Reason.UNAVAILABLE)
            begin = now
            lastTimestamp = sample.nanos.last()
            lastInWindow = lastTimestamp
            return State.Running(60).also { state = it }
        }
        if (sample.source == FrameTelemetry.Source.UNAVAILABLE || prev == null) return fail(Reason.UNAVAILABLE)
        val delta = sample.count - prev.count
        if (delta < 0 || delta > sample.nanos.size) return fail(Reason.INCOMPLETE)
        val end = begin + RUN_NS
        if (delta > 0) {
            val first = sample.nanos.size - delta.toInt()
            for (i in first until sample.nanos.size) {
                val stamp = sample.nanos[i]
                if (stamp <= lastTimestamp) return fail(Reason.INCOMPLETE)
                if (stamp > begin && stamp <= end) {
                    frames++
                    lastInWindow=stamp
                    if (lastTimestamp > begin) intervals.add(stamp - lastTimestamp)
                    if (frames > MAX_FRAMES) return fail(Reason.INCOMPLETE)
                }
                lastTimestamp = stamp
            }
        }
        previous = sample
        // Do not turn a stuck game or disconnected surface into a benchmark score.
        if (minOf(now, end) - lastInWindow > STALE_NS) return fail(Reason.INSUFFICIENT)
        if (now < end) return State.Running(seconds(end - now)).also { state = it }
        if (frames < MIN_FRAMES || intervals.size < MIN_FRAMES - 1) return fail(Reason.INSUFFICIENT)
        intervals.sort()
        // Quantiles calculated on observed inter-frame intervals (not CPU/GPU timings).
        val count = intervals.size
        val middle = count / 2
        val median = if (count % 2 == 0) (intervals[middle - 1] / 2.0 + intervals[middle] / 2.0) else intervals[middle].toDouble()
        val p95 = intervals[(ceil(count * 0.95).toInt() - 1).coerceIn(0, count - 1)]
        // 1% low: reciprocal of the mean of the slowest ceil(1%) frame intervals.
        val slowCount = ceil(count * 0.01).toInt().coerceAtLeast(1)
        val slowMeanNs = intervals.subList(count - slowCount, count).average()
        val low = (1e9 / slowMeanNs).takeIf { it.isFinite() && it > 0 }
        return State.Completed(Result(sample.source, frames, count, frames * 1e9 / RUN_NS,
            median / 1e6, p95 / 1e6, context, low)).also { state = it }
    }

    companion object {
        const val WARMUP_NS = 5_000_000_000L
        const val RUN_NS = 60_000_000_000L
        private const val STALE_NS = 3_000_000_000L
        private const val MIN_FRAMES = 30
        private const val MAX_FRAMES = 200_000
        private fun seconds(nanos: Long) = ceil(nanos / 1e9).toInt().coerceAtLeast(0)
    }
}
