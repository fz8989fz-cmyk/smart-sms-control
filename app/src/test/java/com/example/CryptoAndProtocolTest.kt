package com.example

import com.example.protocol.BinaryPayloadCodec
import com.example.protocol.ControllerCommand
import com.example.protocol.ControllerResponse
import com.example.protocol.DurationFormatter
import com.example.protocol.Esp32HardwareMap
import com.example.protocol.LegacyStatusParser
import com.example.security.CryptoProtocol
import com.example.security.ProtocolTestVectors
import com.example.security.ReplayGuard
import com.example.security.ReplayStatus
import com.example.security.SmsSegmentCalculator
import com.example.transport.SimCardInfo
import com.example.transport.SimResolutionResult
import com.example.transport.SmsDirectTransport
import com.example.transport.SppFrameAccumulator
import com.example.transport.WifiFrameEnvelopeJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class CryptoAndProtocolTest {

    @Test
    fun allProtocolSelfTestVectorsPass() {
        val results = ProtocolTestVectors.runAllSelfTests()
        assertTrue(results.isNotEmpty())
        results.forEach { res ->
            assertTrue("Test vector failed: ${res.name} -> ${res.detail}", res.passed)
        }
    }

    @Test
    fun authoritativeEsp32HardwareMapMatchesV284Firmware() {
        assertArrayEquals(intArrayOf(27, 14, 13, 4, 18, 19, 23, 5), Esp32HardwareMap.RELAY_GPIOS)
        assertArrayEquals(intArrayOf(34, 35, 36, 39), Esp32HardwareMap.INPUT_GPIOS)
        assertArrayEquals(intArrayOf(32, 33), Esp32HardwareMap.BUTTON_GPIOS)
        assertEquals(25, Esp32HardwareMap.ULTRASONIC_TRIG_GPIO)
        assertEquals(26, Esp32HardwareMap.ULTRASONIC_ECHO_GPIO)
        assertEquals(21, Esp32HardwareMap.I2C_SDA_GPIO)
        assertEquals(22, Esp32HardwareMap.I2C_SCL_GPIO)
        assertEquals("SMART SMS CONTROL", Esp32HardwareMap.WIFI_REQUIRED_SSID)
    }

    @Test
    fun directionalKeysAreDistinctAndDeterministic() {
        val a2e1 = CryptoProtocol.deriveDirectionalKey(
            ProtocolTestVectors.VECTOR_MASTER_SECRET,
            CryptoProtocol.Direction.ANDROID_TO_ESP32
        )
        val a2e2 = CryptoProtocol.deriveDirectionalKey(
            ProtocolTestVectors.VECTOR_MASTER_SECRET,
            CryptoProtocol.Direction.ANDROID_TO_ESP32
        )
        val e2a = CryptoProtocol.deriveDirectionalKey(
            ProtocolTestVectors.VECTOR_MASTER_SECRET,
            CryptoProtocol.Direction.ESP32_TO_ANDROID
        )
        assertArrayEquals(a2e1, a2e2)
        assertFalse(a2e1.contentEquals(e2a))
    }

    @Test
    fun provisioningRequestAndAckRoundTripVerifiesDigestPrefix() {
        val newMasterKey = ProtocolTestVectors.VECTOR_MASTER_SECRET
        val prefix = CryptoProtocol.keyDigestPrefix(newMasterKey)
        assertEquals(4, prefix.size)

        val reqPayload = BinaryPayloadCodec.encode(
            ControllerCommand.ProvisionMasterKey(keyDigestPrefix = prefix, masterKey = newMasterKey)
        )
        val provEnvelope = CryptoProtocol.encryptProvisioningEnvelope(
            devicePassword = Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD,
            transactionId = 777L,
            plaintextPayload = reqPayload
        )
        val decodedReq = CryptoProtocol.decryptProvisioningEnvelope(
            devicePassword = Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD,
            envelope = provEnvelope
        )
        assertEquals(CryptoProtocol.MessageType.PROV_REQ, decodedReq.messageType)
        assertEquals(777L, decodedReq.transactionId)
        assertArrayEquals(prefix, decodedReq.payload.copyOfRange(1, 5))
        assertArrayEquals(newMasterKey, decodedReq.payload.copyOfRange(5, 37))

        // Simulated ESP32 response encrypted with the NEW E2A key
        val ackPayload = byteArrayOf(0x83.toByte(), 0x01) + prefix + "OK".toByteArray(Charsets.UTF_8)
        val ackEnvelope = CryptoProtocol.encryptEnvelope(
            masterSecret = newMasterKey,
            direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
            messageType = CryptoProtocol.MessageType.PROV_ACK,
            transactionId = 777L,
            plaintextPayload = ackPayload
        )
        val decodedAck = CryptoProtocol.decryptEnvelope(
            masterSecret = newMasterKey,
            direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
            envelope = ackEnvelope
        )
        assertEquals(CryptoProtocol.MessageType.PROV_ACK, decodedAck.messageType)
        val provAck = BinaryPayloadCodec.decodeResponse(decodedAck.payload) as ControllerResponse.ProvisionAck
        assertTrue(provAck.success)
        assertArrayEquals(prefix, provAck.keyDigestPrefix)
        assertEquals("OK", provAck.detail)
    }

    @Test(expected = AEADBadTagException::class)
    fun wrongDirectionKeyFailsGcmAuthentication() {
        val payload = BinaryPayloadCodec.encode(ControllerCommand.RequestStatus)
        val env = CryptoProtocol.encryptEnvelope(
            masterSecret = ProtocolTestVectors.VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = CryptoProtocol.MessageType.CMD,
            transactionId = 42L,
            plaintextPayload = payload
        )
        CryptoProtocol.decryptEnvelope(
            masterSecret = ProtocolTestVectors.VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
            envelope = env
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun unsupportedProtocolVersionRejected() {
        val payload = BinaryPayloadCodec.encode(ControllerCommand.RequestStatus)
        val env = CryptoProtocol.encryptEnvelope(
            masterSecret = ProtocolTestVectors.VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = CryptoProtocol.MessageType.CMD,
            transactionId = 42L,
            plaintextPayload = payload
        )
        env[0] = 0x01
        CryptoProtocol.decryptEnvelope(
            masterSecret = ProtocolTestVectors.VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            envelope = env
        )
    }

    @Test
    fun smsSegmentCalculatorHandlesGsm7AndUcs2Correctly() {
        val cmdPayload = BinaryPayloadCodec.encode(ControllerCommand.SetOutput(2, true))
        val env = CryptoProtocol.encryptEnvelope(
            masterSecret = ProtocolTestVectors.VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = CryptoProtocol.MessageType.CMD,
            transactionId = 1001L,
            plaintextPayload = cmdPayload
        )
        val frame = CryptoProtocol.encodeFrame(env)
        val est = SmsSegmentCalculator.analyze(frame)
        assertEquals(SmsSegmentCalculator.SmsEncoding.GSM_7, est.encoding)
        assertEquals(1, est.segmentCount)
        assertTrue(est.septetOrUnitCount < 100)

        val persianEst = SmsSegmentCalculator.analyze("سلام کنترلر")
        assertEquals(SmsSegmentCalculator.SmsEncoding.UCS_2, persianEst.encoding)
        assertEquals(1, persianEst.segmentCount)
    }

    @Test
    fun sppFrameAccumulatorHandlesPartialReadsAndMultipleFrames() {
        val acc = SppFrameAccumulator()
        val p1 = "S2:abc".toByteArray()
        val p2 = "def\r\nS2:ghi".toByteArray()
        val p3 = "jkl\n".toByteArray()

        assertTrue(acc.appendChunk(p1, p1.size).isEmpty())
        val f1 = acc.appendChunk(p2, p2.size)
        assertEquals(listOf("S2:abcdef"), f1)
        val f2 = acc.appendChunk(p3, p3.size)
        assertEquals(listOf("S2:ghijkl"), f2)
    }

    @Test
    fun wifiJsonEnvelopeEncodesAndDecodesCleanly() {
        val json = Json { ignoreUnknownKeys = true }
        val encoded = json.encodeToString(WifiFrameEnvelopeJson(v = 2, frame = "S2:TESTFRAME"))
        val decoded = json.decodeFromString<WifiFrameEnvelopeJson>(encoded)
        assertEquals(2, decoded.v)
        assertEquals("S2:TESTFRAME", decoded.frame)
    }

    @Test
    fun multiSimSelectionHandlesSingleDualAndEmptySubscriptions() {
        val sim1 = SimCardInfo(101, 0, 1, "Irancell", "SIM 1", "+989350000001")
        val sim2 = SimCardInfo(202, 1, 2, "MCI", "SIM 2", "+989120000002")

        assertTrue(SmsDirectTransport.selectSim(emptyList(), null) is SimResolutionResult.Error)

        val single = SmsDirectTransport.selectSim(listOf(sim1), null) as SimResolutionResult.Selected
        assertTrue(single.autoSelected)
        assertEquals(101, single.sim.subscriptionId)

        val dualPreferred = SmsDirectTransport.selectSim(listOf(sim1, sim2), 202) as SimResolutionResult.Selected
        assertFalse(dualPreferred.autoSelected)
        assertEquals(202, dualPreferred.sim.subscriptionId)

        val dualFallback = SmsDirectTransport.selectSim(listOf(sim1, sim2), 999) as SimResolutionResult.Selected
        assertEquals(101, dualFallback.sim.subscriptionId)
    }

    @Test
    fun replayGuardRejectsDuplicateTransactionAndNonce() {
        val guard = ReplayGuard()
        val nonce1 = CryptoProtocol.generateNonce96()
        val nonce2 = CryptoProtocol.generateNonce96()
        assertEquals(ReplayStatus.ACCEPTED, guard.checkAndRecordInbound(500L, nonce1, byteArrayOf(1)))
        assertEquals(ReplayStatus.REPLAYED_NONCE, guard.checkAndRecordInbound(501L, nonce1))
        assertEquals(ReplayStatus.DUPLICATE_TRANSACTION, guard.checkAndRecordInbound(500L, nonce2))
    }

    @Test
    fun legacyStatusParserPreservesCompatibility() {
        val legacyText = "STATUS\nOUT1:ON OUT2:OFF OUT3:ON\nIN1:HIGH IN2:LOW\nCSQ:21\nPOOL:45\nARMED"
        val parsed = LegacyStatusParser.parse(legacyText) as? ControllerResponse.StatusSnapshot
        assertNotNull(parsed)
        assertEquals(0b00000101, parsed!!.outputMask)
        assertEquals(0b0001, parsed.inputMask)
        assertEquals(21, parsed.gsmCsq)
        assertEquals(45, parsed.poolDistanceCm)
        assertTrue(parsed.securityArmed)
        assertTrue(parsed.fromLegacyParser)
    }

    @Test
    fun durationFormatterConvertsMinutesToHours() {
        assertEquals("1.5 hours", DurationFormatter.formatDuration(90 * 60, isPersian = false))
        assertEquals("2.5 hours", DurationFormatter.formatDuration(150 * 60, isPersian = false))
    }
}
