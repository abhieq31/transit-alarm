package io.github.abhieq31.transitalarm.geo

import io.github.abhieq31.transitalarm.data.TriggerType
import kotlin.math.max
import kotlin.math.min

/** A single location reading. */
data class Fix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timeMillis: Long,
    /** Ground speed in m/s if the provider reported one, else null. */
    val speedMps: Float? = null,
)

data class Evaluation(
    val distanceMeters: Double,
    val triggered: Boolean,
    /** True if the fix was too inaccurate to make a decision with. */
    val ignored: Boolean,
    /** DEPART only: we haven't seen the user inside the zone yet. */
    val waitingToEnter: Boolean,
    /** Best-effort speed estimate in m/s (null when unknown). */
    val speedMps: Double?,
)

/**
 * Decides when an alarm should ring. Pure logic (no Android APIs) so it is unit tested.
 *
 * Design goal: never sleep through your stop. When in doubt we ring a little early
 * rather than late.
 *  - ARRIVE rings on the first fix inside the radius, or if the straight line between
 *    two consecutive fixes passed through the radius (e.g. the bus sped past between
 *    readings).
 *  - DEPART rings after two consecutive confident fixes outside the radius (plus a small
 *    margin), once the user has been seen inside it. This filters out GPS jitter.
 */
class TriggerEvaluator(
    val targetLat: Double,
    val targetLon: Double,
    val radiusMeters: Int,
    val type: TriggerType,
    wasInside: Boolean = false,
) {
    var wasInside: Boolean = wasInside
        private set
    private var outsideCount = 0
    private var last: Fix? = null

    fun onFix(fix: Fix): Evaluation {
        val distance = Geo.distanceMeters(fix.latitude, fix.longitude, targetLat, targetLon)
        val prev = last
        val speed = fix.speedMps?.toDouble()?.takeIf { it > 0 } ?: prev?.let { p ->
            val dt = (fix.timeMillis - p.timeMillis) / 1000.0
            if (dt in 1.0..600.0) Geo.distanceMeters(p.latitude, p.longitude, fix.latitude, fix.longitude) / dt else null
        }

        if (!fix.accuracyMeters.isFinite() || fix.accuracyMeters > MAX_USABLE_ACCURACY_M) {
            return Evaluation(distance, triggered = false, ignored = true, waitingToEnter = type == TriggerType.DEPART && !wasInside, speedMps = speed)
        }
        last = fix

        val triggered = when (type) {
            TriggerType.ARRIVE -> {
                val maxTriggerAccuracy = max(radiusMeters * 2f, 500f)
                fix.accuracyMeters <= maxTriggerAccuracy &&
                    (distance <= radiusMeters || (prev != null && passedThrough(prev, fix)))
            }
            TriggerType.DEPART -> {
                val margin = max(MIN_DEPART_MARGIN_M, min(fix.accuracyMeters.toDouble(), radiusMeters / 2.0))
                when {
                    distance <= radiusMeters -> { wasInside = true; outsideCount = 0; false }
                    wasInside && distance > radiusMeters + margin && fix.accuracyMeters <= max(radiusMeters, 100) -> {
                        outsideCount++
                        outsideCount >= DEPART_CONFIRMATIONS
                    }
                    else -> false
                }
            }
        }
        return Evaluation(distance, triggered, ignored = false, waitingToEnter = type == TriggerType.DEPART && !wasInside, speedMps = speed)
    }

    private fun passedThrough(a: Fix, b: Fix): Boolean {
        if (b.timeMillis - a.timeMillis > MAX_GAP_FOR_INTERPOLATION_MS) return false
        // Only interpolate between reasonably precise fixes, otherwise jitter could fake a pass.
        val maxAcc = max(radiusMeters.toFloat(), 100f)
        if (a.accuracyMeters > maxAcc || b.accuracyMeters > maxAcc) return false
        return Geo.distanceToSegmentMeters(targetLat, targetLon, a.latitude, a.longitude, b.latitude, b.longitude) <= radiusMeters
    }

    companion object {
        /** Fixes worse than this are useless for a stop-level decision. */
        const val MAX_USABLE_ACCURACY_M = 1500f
        const val MIN_DEPART_MARGIN_M = 20.0
        const val DEPART_CONFIRMATIONS = 2
        const val MAX_GAP_FOR_INTERPOLATION_MS = 5 * 60 * 1000L

        /** Fastest vehicle speed we plan for when choosing the update rate (~110 km/h). */
        private const val MAX_SPEED_MPS = 30.0

        /**
         * How often to ask for a fix, given the distance to the zone boundary. Far away we
         * save battery; close by we poll every couple of seconds.
         */
        fun suggestedIntervalMillis(distanceToBoundaryMeters: Double): Long {
            val seconds = (distanceToBoundaryMeters / MAX_SPEED_MPS) / 3.0
            return (seconds.coerceIn(2.0, 60.0) * 1000).toLong()
        }

        fun etaSeconds(distanceMeters: Double, radiusMeters: Int, speedMps: Double?): Long? {
            if (speedMps == null || speedMps < 1.0) return null
            val remaining = distanceMeters - radiusMeters
            if (remaining <= 0) return 0
            return (remaining / speedMps).toLong()
        }
    }
}
