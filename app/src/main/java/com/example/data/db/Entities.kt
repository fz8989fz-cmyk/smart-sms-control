package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "outputs")
data class OutputEntity(
    @PrimaryKey val index: Int, // 0..7
    val gpio: Int,
    val customName: String,
    val isOn: Boolean = false,
    val timerRemainingSec: Int = 0,
    val timerTotalSec: Int = 0,
    val scheduleJson: String = "",
    val lastOnTimestamp: Long? = null,
    val lastOffTimestamp: Long? = null,
    val lastCommand: String = "",
    val lastConfirmedState: Boolean = false,
    val totalActivations: Int = 0,
    val lastUpdatedByEsp: Boolean = false
)

@Entity(tableName = "inputs")
data class InputEntity(
    @PrimaryKey val index: Int, // 0..3
    val gpioLabel: String,
    val customName: String,
    val isTriggered: Boolean = false,
    val lastChangeTimestamp: Long? = null,
    val linkedOutputIndex: Int? = null,
    val securityZoneEnabled: Boolean = false
)

enum class LogCategory {
    COMMAND,
    COMMUNICATION,
    SYSTEM,
    OUTPUT_ACTIVITY,
    INPUT_EVENT,
    SECURITY
}

enum class LogSource {
    ANDROID,
    ESP32
}

@Entity(tableName = "logs")
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val source: String,
    val timestamp: Long,
    val transport: String,
    val transactionId: Long? = null,
    val messageType: String = "",
    val destination: String = "",
    val sender: String = "",
    val humanSummaryEn: String,
    val humanSummaryFa: String,
    val technicalDetail: String = "",
    val deviceResponse: String = "",
    val deliveryStatus: String = "",
    val executionStatus: String,
    val responseTimeMs: Long? = null,
    val responseTimestamp: Long? = null,
    val smsSegments: Int? = null,
    val smsEncoding: String? = null,
    val simSubscriptionId: Int? = null,
    val simSlot: Int? = null,
    val carrierName: String = "",
    val estimatedCostDisplay: String = "",
    val errorDetail: String = ""
)

@Entity(tableName = "pool_samples")
data class PoolSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val distanceCm: Int,
    val waterLevelCm: Float,
    val fillPercentage: Float,
    val volumeLiters: Float
)

@Entity(tableName = "device_state")
data class DeviceStateEntity(
    @PrimaryKey val id: Int = 1,
    val sim800State: String = "Unknown",
    val gsmSignalCsq: Int = 0,
    val securityArmed: Boolean = false,
    val lastSuccessfulStatusTime: Long? = null,
    val lastSuccessfulCommTime: Long? = null,
    val lastResponseTimeMs: Long? = null,
    val firmwareVersion: String = "Compat v1/v2",
    val protocolVersion: Int = 2
)
