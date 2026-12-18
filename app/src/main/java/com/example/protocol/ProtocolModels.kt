package com.example.protocol

import kotlinx.serialization.Serializable

/**
 * Authoritative ESP32 Hardware Pinout from v2.8.4_PinChange_InputStatus.ino.
 */
object Esp32HardwareMap {
    val RELAY_GPIOS = intArrayOf(27, 14, 13, 4, 18, 19, 23, 5)
    val INPUT_GPIOS = intArrayOf(34, 35, 36, 39)
    val BUTTON_GPIOS = intArrayOf(32, 33)
    const val ULTRASONIC_TRIG_GPIO = 25
    const val ULTRASONIC_ECHO_GPIO = 26
    const val I2C_SDA_GPIO = 21
    const val I2C_SCL_GPIO = 22
    const val WIFI_REQUIRED_SSID = "SMART SMS CONTROL"
    const val DEFAULT_DEVICE_PASSWORD = "12345678"
    const val DEFAULT_ESP32_WIFI_IP = "192.168.4.1"
    const val DEFAULT_ESP32_WIFI_PORT = 80
}

enum class DurationUnit {
    SECONDS,
    MINUTES,
    HOURS
}

object DurationFormatter {
    /**
     * Converts large minute values to hours automatically (e.g. 90 min = 1.5 hours, 150 min = 2.5 hours).
     */
    fun formatDuration(seconds: Int, isPersian: Boolean): String {
        if (seconds <= 0) return if (isPersian) "۰ ثانیه" else "0 sec"
        return when {
            seconds < 60 -> if (isPersian) "$seconds ثانیه" else "$seconds sec"
            seconds % 3600 == 0 -> {
                val hrs = seconds / 3600
                if (isPersian) "$hrs ساعت" else "$hrs hr"
            }
            seconds >= 3600 -> {
                val hrs = seconds / 3600.0
                val formatted = if (hrs % 1.0 == 0.0) hrs.toInt().toString() else "%.1f".format(hrs)
                if (isPersian) "$formatted ساعت" else "$formatted hours"
            }
            else -> {
                val mins = seconds / 60
                val remSec = seconds % 60
                if (remSec == 0) {
                    if (isPersian) "$mins دقیقه" else "$mins min"
                } else {
                    if (isPersian) "$mins دقیقه و $remSec ثانیه" else "${mins}m ${remSec}s"
                }
            }
        }
    }

    fun formatCountdown(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun toSeconds(value: Int, unit: DurationUnit): Int = when (unit) {
        DurationUnit.SECONDS -> value.coerceAtLeast(1)
        DurationUnit.MINUTES -> (value * 60).coerceAtLeast(60)
        DurationUnit.HOURS -> (value * 3600).coerceAtLeast(3600)
    }
}

@Serializable
data class OutputScheduleConfig(
    val timedOnEnabled: Boolean = false,
    val timedOnSeconds: Int = 0,
    val timedOffEnabled: Boolean = false,
    val timedOffSeconds: Int = 0,
    val cycleEnabled: Boolean = false,
    val cycleOnSeconds: Int = 60,
    val cycleOffSeconds: Int = 60,
    val dailyEnabled: Boolean = false,
    val dailyOnTime: String = "08:00",
    val dailyOffTime: String = "20:00",
    val weeklyDaysMask: Int = 0, // Bit 0 = Sat .. Bit 6 = Fri or Mon..Sun
    val monthlyDaysMask: Int = 0, // Bits 0..30 for days 1..31
    val specificOnTime: String = "",
    val specificOffTime: String = ""
)

sealed class ControllerCommand {
    abstract val commandCode: Byte

    data class SetOutput(
        val outputIndex: Int, // 0..7
        val turnOn: Boolean,
        val durationSeconds: Int = 0 // 0 = indefinite
    ) : ControllerCommand() {
        override val commandCode: Byte = if (durationSeconds > 0) 0x02 else 0x01
    }

    data class SetOutputSchedule(
        val outputIndex: Int,
        val schedule: OutputScheduleConfig
    ) : ControllerCommand() {
        override val commandCode: Byte = 0x03
    }

    data object RequestStatus : ControllerCommand() {
        override val commandCode: Byte = 0x10
    }

    data class RequestHistory(val sinceEpochSec: Long = 0L) : ControllerCommand() {
        override val commandCode: Byte = 0x11
    }

    data class ChangeDevicePassword(
        val currentPassword: String,
        val newPassword: String
    ) : ControllerCommand() {
        override val commandCode: Byte = 0x20
    }

    data class SetSimPin(val simPin: String) : ControllerCommand() {
        override val commandCode: Byte = 0x21
    }

    data class UpdateAuthorizedNumber(
        val phoneNumber: String,
        val add: Boolean
    ) : ControllerCommand() {
        override val commandCode: Byte = 0x22
    }

    data class SetSecurityArmed(val armed: Boolean) : ControllerCommand() {
        override val commandCode: Byte = 0x23
    }

    data class UpdatePoolConfig(
        val lengthCm: Int,
        val widthCm: Int,
        val depthCm: Int,
        val overflowOffsetCm: Int
    ) : ControllerCommand() {
        override val commandCode: Byte = 0x30
    }

    data class ProvisionMasterKey(
        val keyDigestPrefix: ByteArray,
        val masterKey: ByteArray
    ) : ControllerCommand() {
        override val commandCode: Byte = 0x40
    }

    data object PingAuth : ControllerCommand() {
        override val commandCode: Byte = 0x00
    }

    fun humanLabel(isPersian: Boolean): String = when (this) {
        is SetOutput -> {
            val num = outputIndex + 1
            if (durationSeconds > 0) {
                val dur = DurationFormatter.formatDuration(durationSeconds, isPersian)
                if (isPersian) "${if (turnOn) "روشن" else "خاموش"} زمان‌دار خروجی $num ($dur)"
                else "Timed ${if (turnOn) "ON" else "OFF"} Output $num ($dur)"
            } else {
                if (isPersian) "${if (turnOn) "روشن کردن" else "خاموش کردن"} خروجی $num"
                else "Turn ${if (turnOn) "ON" else "OFF"} Output $num"
            }
        }
        is SetOutputSchedule -> if (isPersian) "تنظیم زمان‌بندی خروجی ${outputIndex + 1}" else "Configure Schedule Output ${outputIndex + 1}"
        RequestStatus -> if (isPersian) "استعلام وضعیت کامل کنترلر" else "Request Full Controller Status"
        is RequestHistory -> if (isPersian) "دریافت تاریخچه از حافظه ESP32" else "Fetch ESP32 Event History"
        is ChangeDevicePassword -> if (isPersian) "تغییر رمز دستگاه" else "Change Device Password"
        is SetSimPin -> if (isPersian) "تنظیم پین سیم‌کارت" else "Set SIM Card PIN"
        is UpdateAuthorizedNumber -> if (isPersian) "${if (add) "افزودن" else "حذف"} شماره مجاز" else "${if (add) "Add" else "Remove"} Authorized Number"
        is SetSecurityArmed -> if (isPersian) (if (armed) "مسلح کردن سیستم" else "غیرمسلح کردن سیستم") else (if (armed) "Arm Security" else "Disarm Security")
        is UpdatePoolConfig -> if (isPersian) "بروزرسانی ابعاد استخر" else "Update Pool Calibration"
        is ProvisionMasterKey -> if (isPersian) "تخصیص کلید امن AES-256" else "Provision AES-256 Master Key"
        PingAuth -> if (isPersian) "تایید اصالت ارتباط" else "Authenticate Link"
    }
}

sealed class ControllerResponse {
    data class CommandAck(
        val success: Boolean,
        val errorCode: Int,
        val outputMask: Int?, // optional 8-bit relay state
        val detail: String
    ) : ControllerResponse()

    data class StatusSnapshot(
        val outputMask: Int,
        val inputMask: Int,
        val gsmCsq: Int,
        val sim800Ready: Boolean,
        val securityArmed: Boolean,
        val poolDistanceCm: Int?,
        val outputTimersSec: IntArray = IntArray(8),
        val firmwareVersion: String = "v2.0",
        val fromLegacyParser: Boolean = false
    ) : ControllerResponse()

    data class EspHistoryRecord(
        val epochSec: Long,
        val outputIndex: Int,
        val turnedOn: Boolean,
        val triggerSource: String
    )

    data class EspHistoryBatch(
        val records: List<EspHistoryRecord>
    ) : ControllerResponse()

    data class ProvisionAck(
        val success: Boolean,
        val keyDigestPrefix: ByteArray,
        val detail: String
    ) : ControllerResponse()
}
