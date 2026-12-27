package com.movtery.zalithlauncher.feature.performance

/** Session-only ratio relative to the original profile/custom resolution.
 * This policy consumes completed swap measurements, never an assumed GPU rate. */
class AdaptiveFpsPolicy(initialPercent: Int = 100) {
    enum class Thermal { UNKNOWN, COOL, MODERATE, SEVERE }
    enum class Reason { FPS_LOW, HEAT, STABLE }
    data class Adjustment(val percent: Int, val reason: Reason)
    var percent = initialPercent.coerceIn(50, 100)
        private set
    private var low = 0
    private var good = 0
    private var heat = 0
    private var lastChangeNanos: Long? = null

    /** Missing/stalled data or a paused gameplay context breaks a streak. */
    fun suspendMeasurements() { low = 0; good = 0; heat = 0 }

    /** Called with independent ~2-second measurements. Cooldown avoids resize thrashing. */
    fun observe(nowNanos: Long, fps: Double?, target: Int, thermal: Thermal,
                minimumPercent: Int): Adjustment? {
        val floor = minimumPercent.coerceIn(50, 100)
        if (fps == null || !fps.isFinite() || fps <= 0.0 || target <= 0) {
            suspendMeasurements(); return null
        }
        if (lastChangeNanos?.let { nowNanos - it < COOLDOWN_NS } == true) {
            suspendMeasurements(); return null
        }
        low = if (fps < target * .88) low + 1 else 0
        heat = if (thermal == Thermal.SEVERE) heat + 1 else 0
        good = if (thermal != Thermal.MODERATE && thermal != Thermal.SEVERE && fps >= target * .98) good + 1 else 0
        // Increase slowly, including when FPS is capped at the requested target. Decrease
        // faster; a heat decision never overrides another user's setting below the floor.
        val reason = when {
            percent < floor -> Reason.STABLE
            heat >= 2 && percent > floor -> Reason.HEAT
            low >= 3 && percent > floor -> Reason.FPS_LOW
            good >= 8 && percent < 100 -> Reason.STABLE
            else -> return null
        }
        val next = when (reason) {
            Reason.STABLE -> (percent + 5).coerceIn(floor, 100)
            Reason.FPS_LOW, Reason.HEAT -> (percent - 10).coerceIn(floor, 100)
        }
        if (next == percent) return null
        percent = next; lastChangeNanos = nowNanos; suspendMeasurements()
        return Adjustment(next, reason)
    }

    companion object {
        const val COOLDOWN_NS = 8_000_000_000L
        // VSync and the saved in-game FPS cap are upper bounds, not evidence of FPS.
        fun effectiveTarget(requested: Int, cap: Int?, vsyncRefresh: Float?): Int {
            val finiteRefresh = vsyncRefresh?.takeIf { it.isFinite() && it >= 1f }?.toInt()
            return listOfNotNull(requested.coerceIn(30,120), cap?.takeIf { it > 0 }, finiteRefresh).minOrNull()!!
        }
        /** Stay above both the selected floor and the minimum safe GUI dimension where possible. */
        fun minimumScale(baseWidth: Int, baseHeight: Int, userFloor: Int): Int {
            if (baseWidth <= 0 || baseHeight <= 0) return 100
            val shortSide = minOf(baseWidth,baseHeight)
            val guiFloor = ((240L * 100 + shortSide - 1) / shortSide).toInt().coerceIn(50,100)
            return maxOf(guiFloor,userFloor.coerceIn(50,100))
        }
    }
}
