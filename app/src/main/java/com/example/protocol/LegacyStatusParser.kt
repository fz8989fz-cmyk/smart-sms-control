package com.example.protocol

/**
 * Compatibility parser for existing ESP32 Smart SMS Controller textual Status and StatusN responses.
 * Preserves support for existing firmware during migration to AES-256-GCM Protocol v2.
 */
object LegacyStatusParser {

    private val outputLineRegex = Regex("""(?:OUT|R|RELAY)\s*([1-8])\s*[:=]\s*(ON|OFF|1|0)""", RegexOption.IGNORE_CASE)
    private val inputLineRegex = Regex("""(?:IN|INPUT)\s*([1-4])\s*[:=]\s*(ON|OFF|HIGH|LOW|1|0)""", RegexOption.IGNORE_CASE)
    private val csqRegex = Regex("""(?:CSQ|SIG|SIGNAL)\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val poolRegex = Regex("""(?:POOL|DIST|WATER)\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val ackOutputRegex = Regex("""(?:OUT|RELAY)\s*([1-8])\s+(ON|OFF)\s*(?:OK|DONE)?""", RegexOption.IGNORE_CASE)

    fun canParse(text: String): Boolean {
        val upper = text.trim().uppercase()
        return upper.startsWith("STATUS") ||
            outputLineRegex.containsMatchIn(text) ||
            ackOutputRegex.containsMatchIn(text) ||
            upper == "OK" ||
            upper.startsWith("ERR")
    }

    fun parse(text: String): ControllerResponse? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        if (outputLineRegex.containsMatchIn(trimmed) || trimmed.uppercase().startsWith("STATUS")) {
            var outputMask = 0
            outputLineRegex.findAll(trimmed).forEach { match ->
                val idx = match.groupValues[1].toInt() - 1
                val valStr = match.groupValues[2].uppercase()
                if (valStr == "ON" || valStr == "1") {
                    outputMask = outputMask or (1 shl idx)
                }
            }
            var inputMask = 0
            inputLineRegex.findAll(trimmed).forEach { match ->
                val idx = match.groupValues[1].toInt() - 1
                val valStr = match.groupValues[2].uppercase()
                if (valStr == "ON" || valStr == "HIGH" || valStr == "1") {
                    inputMask = inputMask or (1 shl idx)
                }
            }
            val csq = csqRegex.find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val poolDist = poolRegex.find(trimmed)?.groupValues?.get(1)?.toIntOrNull()
            val armed = trimmed.contains("ARMED", ignoreCase = true) && !trimmed.contains("DISARMED", ignoreCase = true)
            val simReady = !trimmed.contains("SIM:ERR", ignoreCase = true)
            return ControllerResponse.StatusSnapshot(
                outputMask = outputMask,
                inputMask = inputMask,
                gsmCsq = csq,
                sim800Ready = simReady,
                securityArmed = armed,
                poolDistanceCm = poolDist,
                firmwareVersion = "Legacy Text",
                fromLegacyParser = true
            )
        }

        ackOutputRegex.find(trimmed)?.let { m ->
            val idx = m.groupValues[1].toInt() - 1
            val on = m.groupValues[2].equals("ON", ignoreCase = true)
            return ControllerResponse.CommandAck(
                success = true,
                errorCode = 0,
                outputMask = null,
                detail = "Legacy ACK: OUT${idx + 1}=${if (on) "ON" else "OFF"}"
            )
        }

        if (trimmed.equals("OK", ignoreCase = true)) {
            return ControllerResponse.CommandAck(true, 0, null, "Legacy OK")
        }
        if (trimmed.startsWith("ERR", ignoreCase = true)) {
            return ControllerResponse.CommandAck(false, 1, null, trimmed)
        }
        return null
    }
}
