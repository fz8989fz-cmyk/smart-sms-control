package com.example.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Compact binary payload codec shared between Android and ESP32 Protocol v2.
 * All multi-byte integers are Big-Endian (network byte order).
 */
object BinaryPayloadCodec {

    fun encode(command: ControllerCommand): ByteArray {
        return when (command) {
            is ControllerCommand.PingAuth -> byteArrayOf(command.commandCode, 0x01)
            is ControllerCommand.RequestStatus -> byteArrayOf(command.commandCode)
            is ControllerCommand.RequestHistory -> {
                ByteBuffer.allocate(5).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .putInt(command.sinceEpochSec.toInt())
                    .array()
            }
            is ControllerCommand.SetOutput -> {
                if (command.durationSeconds <= 0) {
                    byteArrayOf(
                        command.commandCode,
                        command.outputIndex.toByte(),
                        if (command.turnOn) 1 else 0
                    )
                } else {
                    ByteBuffer.allocate(7).order(ByteOrder.BIG_ENDIAN)
                        .put(command.commandCode)
                        .put(command.outputIndex.toByte())
                        .put(if (command.turnOn) 1 else 0)
                        .putInt(command.durationSeconds)
                        .array()
                }
            }
            is ControllerCommand.SetOutputSchedule -> {
                val s = command.schedule
                val flags = (if (s.cycleEnabled) 1 else 0) or
                    (if (s.dailyEnabled) 2 else 0) or
                    (if (s.timedOnEnabled) 4 else 0) or
                    (if (s.timedOffEnabled) 8 else 0)
                val (onH, onM) = parseHm(s.specificOnTime.ifBlank { s.dailyOnTime })
                val (offH, offM) = parseHm(s.specificOffTime.ifBlank { s.dailyOffTime })
                ByteBuffer.allocate(24).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .put(command.outputIndex.toByte())
                    .put(flags.toByte())
                    .putInt(s.cycleOnSeconds)
                    .putInt(s.cycleOffSeconds)
                    .put(s.weeklyDaysMask.toByte())
                    .putInt(s.monthlyDaysMask)
                    .put(onH.toByte())
                    .put(onM.toByte())
                    .put(offH.toByte())
                    .put(offM.toByte())
                    .putInt(if (s.timedOnEnabled) s.timedOnSeconds else s.timedOffSeconds)
                    .array()
            }
            is ControllerCommand.ChangeDevicePassword -> {
                val cur = command.currentPassword.toByteArray(Charsets.US_ASCII)
                val nxt = command.newPassword.toByteArray(Charsets.US_ASCII)
                ByteBuffer.allocate(3 + cur.size + nxt.size).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .put(cur.size.toByte())
                    .put(cur)
                    .put(nxt.size.toByte())
                    .put(nxt)
                    .array()
            }
            is ControllerCommand.SetSimPin -> {
                val pin = command.simPin.toByteArray(Charsets.US_ASCII)
                ByteBuffer.allocate(2 + pin.size).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .put(pin.size.toByte())
                    .put(pin)
                    .array()
            }
            is ControllerCommand.UpdateAuthorizedNumber -> {
                val num = command.phoneNumber.toByteArray(Charsets.US_ASCII)
                ByteBuffer.allocate(3 + num.size).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .put(if (command.add) 1 else 0)
                    .put(num.size.toByte())
                    .put(num)
                    .array()
            }
            is ControllerCommand.SetSecurityArmed -> {
                byteArrayOf(command.commandCode, if (command.armed) 1 else 0)
            }
            is ControllerCommand.UpdatePoolConfig -> {
                ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .put(command.commandCode)
                    .putShort(command.lengthCm.toShort())
                    .putShort(command.widthCm.toShort())
                    .putShort(command.depthCm.toShort())
                    .putShort(command.overflowOffsetCm.toShort())
                    .array()
            }
            is ControllerCommand.ProvisionMasterKey -> {
                ByteBuffer.allocate(1 + command.keyDigestPrefix.size + command.masterKey.size)
                    .put(command.commandCode)
                    .put(command.keyDigestPrefix)
                    .put(command.masterKey)
                    .array()
            }
        }
    }

    fun decodeResponse(payload: ByteArray): ControllerResponse {
        require(payload.isNotEmpty()) { "Empty decrypted payload" }
        val tag = payload[0]
        return when (tag.toInt() and 0xFF) {
            0x80 -> { // Command ACK
                val success = payload.size > 1 && payload[1].toInt() == 1
                val errorCode = if (payload.size > 2) payload[2].toInt() and 0xFF else 0
                val outputMask = if (payload.size > 3 && payload[3].toInt() != -1) payload[3].toInt() and 0xFF else null
                val detail = if (payload.size > 4) String(payload, 4, payload.size - 4, Charsets.UTF_8) else ""
                ControllerResponse.CommandAck(success, errorCode, outputMask, detail)
            }
            0x81 -> { // Status Snapshot
                require(payload.size >= 9) { "Invalid status payload length: ${payload.size}" }
                val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
                buf.get() // skip 0x81
                val outputMask = buf.get().toInt() and 0xFF
                val inputMask = buf.get().toInt() and 0xFF
                val gsmCsq = buf.get().toInt() and 0xFF
                val flags = buf.get().toInt() and 0xFF
                val simReady = (flags and 0x01) != 0
                val armed = (flags and 0x02) != 0
                val poolDistRaw = buf.short.toInt()
                val poolDist = if (poolDistRaw < 0) null else poolDistRaw
                val timers = IntArray(8)
                if (buf.remaining() >= 16) {
                    for (i in 0 until 8) {
                        timers[i] = buf.short.toInt() and 0xFFFF
                    }
                }
                ControllerResponse.StatusSnapshot(
                    outputMask = outputMask,
                    inputMask = inputMask,
                    gsmCsq = gsmCsq,
                    sim800Ready = simReady,
                    securityArmed = armed,
                    poolDistanceCm = poolDist,
                    outputTimersSec = timers
                )
            }
            0x82 -> { // ESP History Batch
                val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
                buf.get()
                val count = if (buf.hasRemaining()) buf.get().toInt() and 0xFF else 0
                val list = mutableListOf<ControllerResponse.EspHistoryRecord>()
                repeat(count) {
                    if (buf.remaining() >= 6) {
                        val epoch = buf.int.toLong() and 0xFFFFFFFFL
                        val outIdx = buf.get().toInt() and 0x07
                        val stateByte = buf.get().toInt() and 0xFF
                        val on = (stateByte and 0x01) != 0
                        val src = when ((stateByte shr 1) and 0x03) {
                            0 -> "SMS"
                            1 -> "BT"
                            2 -> "WIFI"
                            else -> "BTN"
                        }
                        list.add(ControllerResponse.EspHistoryRecord(epoch, outIdx, on, src))
                    }
                }
                ControllerResponse.EspHistoryBatch(list)
            }
            0x83 -> { // Provision ACK
                val success = payload.size > 1 && payload[1].toInt() == 1
                val prefix = if (payload.size >= 6) payload.copyOfRange(2, 6) else ByteArray(0)
                val detail = if (payload.size > 6) String(payload, 6, payload.size - 6, Charsets.UTF_8) else ""
                ControllerResponse.ProvisionAck(success, prefix, detail)
            }
            else -> {
                ControllerResponse.CommandAck(
                    success = false,
                    errorCode = 0xFE,
                    outputMask = null,
                    detail = "Unknown response code: 0x%02X".format(tag)
                )
            }
        }
    }

    private fun parseHm(hm: String): Pair<Int, Int> {
        val parts = hm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return h to m
    }
}
