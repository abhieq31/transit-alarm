package io.github.abhieq31.transitalarm.service

import kotlinx.coroutines.flow.MutableStateFlow

/** Live, in-memory status of active trips, shown in the UI. */
data class LiveInfo(
    val distanceMeters: Double?,
    val etaSeconds: Long?,
    val accuracyMeters: Float?,
    val lastFixMillis: Long,
    val waitingToEnter: Boolean,
)

object LiveStatus {
    val info = MutableStateFlow<Map<Int, LiveInfo>>(emptyMap())
    val ringingAlarmId = MutableStateFlow<Int?>(null)
    val locationOff = MutableStateFlow(false)
}
