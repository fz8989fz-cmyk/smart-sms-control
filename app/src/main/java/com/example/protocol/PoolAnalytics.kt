package com.example.protocol

import com.example.data.db.PoolSampleEntity
import com.example.data.prefs.PoolConfig
import kotlin.math.abs

enum class PoolAlertState {
    NO_DATA,
    LOW_LEVEL,
    NORMAL,
    HIGH_OVERFLOW_WARNING
}

data class PoolTelemetryUi(
    val latestWaterLevelCm: Float?,
    val fillPercentage: Float?,
    val volumeLiters: Float?,
    val maxCapacityLiters: Float,
    val alertState: PoolAlertState,
    val estimatedFillMinutes: Int?,   // null if insufficient valid measurement history
    val estimatedEmptyMinutes: Int?,  // null if insufficient valid measurement history
    val lastMeasuredAtMs: Long?
)

object PoolAnalytics {
    private const val MIN_RATE_CM_PER_MIN = 0.05f
    private const val MIN_SPAN_MS = 60_000L

    fun analyze(config: PoolConfig, samplesDesc: List<PoolSampleEntity>): PoolTelemetryUi {
        val maxWaterCm = config.maxWaterHeightCm
        val maxCapacityLiters = config.lengthMeters * config.widthMeters * (maxWaterCm / 100f) * 1000f
        val latest = samplesDesc.firstOrNull()
            ?: return PoolTelemetryUi(
                latestWaterLevelCm = null,
                fillPercentage = null,
                volumeLiters = null,
                maxCapacityLiters = maxCapacityLiters,
                alertState = PoolAlertState.NO_DATA,
                estimatedFillMinutes = null,
                estimatedEmptyMinutes = null,
                lastMeasuredAtMs = null
            )

        val alert = when {
            latest.waterLevelCm >= maxWaterCm -> PoolAlertState.HIGH_OVERFLOW_WARNING
            latest.fillPercentage <= 20f -> PoolAlertState.LOW_LEVEL
            else -> PoolAlertState.NORMAL
        }

        // Only estimate filling/emptying ETA when at least 3 real samples span >= 1 minute
        var fillEtaMin: Int? = null
        var emptyEtaMin: Int? = null
        if (samplesDesc.size >= 3) {
            val recent = samplesDesc.take(6)
            val newest = recent.first()
            val oldest = recent.last()
            val dtMs = newest.timestamp - oldest.timestamp
            if (dtMs >= MIN_SPAN_MS) {
                val dtMin = dtMs / 60_000f
                val deltaCm = newest.waterLevelCm - oldest.waterLevelCm
                val rateCmPerMin = deltaCm / dtMin
                if (rateCmPerMin > MIN_RATE_CM_PER_MIN && newest.waterLevelCm < maxWaterCm) {
                    fillEtaMin = ((maxWaterCm - newest.waterLevelCm) / rateCmPerMin).toInt().coerceAtLeast(1)
                } else if (rateCmPerMin < -MIN_RATE_CM_PER_MIN && newest.waterLevelCm > 0f) {
                    emptyEtaMin = (newest.waterLevelCm / abs(rateCmPerMin)).toInt().coerceAtLeast(1)
                }
            }
        }

        return PoolTelemetryUi(
            latestWaterLevelCm = latest.waterLevelCm,
            fillPercentage = latest.fillPercentage,
            volumeLiters = latest.volumeLiters,
            maxCapacityLiters = maxCapacityLiters,
            alertState = alert,
            estimatedFillMinutes = fillEtaMin,
            estimatedEmptyMinutes = emptyEtaMin,
            lastMeasuredAtMs = latest.timestamp
        )
    }
}
