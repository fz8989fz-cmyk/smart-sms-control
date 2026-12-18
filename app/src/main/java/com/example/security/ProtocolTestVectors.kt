package com.example.security

import com.example.protocol.BinaryPayloadCodec
import com.example.protocol.ControllerCommand
import com.example.protocol.ControllerResponse
import javax.crypto.AEADBadTagException

/**
 * Deterministic protocol & cryptographic test vectors shared with ESP32 firmware tests.
 */
object ProtocolTestVectors {

    data class TestVectorResult(
        val name: String,
        val passed: Boolean,
        val detail: String
    )

    // Fixed 256-bit Master Secret for deterministic cross-platform vector verification
    val VECTOR_MASTER_SECRET = CryptoProtocol.hexToBytes(
        "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"
    )
    val VECTOR_NONCE_96 = CryptoProtocol.hexToBytes("a1b2c3d4e5f60708090a0b0c")
    const val VECTOR_TX_ID = 0x000004D2L // 1234

    fun runAllSelfTests(): List<TestVectorResult> {
        val results = mutableListOf<TestVectorResult>()

        // 1. HKDF directional key separation
        val keyA2E = CryptoProtocol.deriveDirectionalKey(VECTOR_MASTER_SECRET, CryptoProtocol.Direction.ANDROID_TO_ESP32)
        val keyE2A = CryptoProtocol.deriveDirectionalKey(VECTOR_MASTER_SECRET, CryptoProtocol.Direction.ESP32_TO_ANDROID)
        results += TestVectorResult(
            name = "HKDF-SHA256 Directional Keys",
            passed = !keyA2E.contentEquals(keyE2A) && keyA2E.size == 32 && keyE2A.size == 32,
            detail = "A2E=${CryptoProtocol.bytesToHex(keyA2E).take(16)}… E2A=${CryptoProtocol.bytesToHex(keyE2A).take(16)}…"
        )

        // 2. AES-256-GCM Encrypt & Decrypt Roundtrip
        val cmdPayload = BinaryPayloadCodec.encode(ControllerCommand.SetOutput(0, true))
        val envelope = CryptoProtocol.encryptEnvelope(
            masterSecret = VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = CryptoProtocol.MessageType.CMD,
            transactionId = VECTOR_TX_ID,
            plaintextPayload = cmdPayload,
            explicitNonce = VECTOR_NONCE_96
        )
        val decrypted = CryptoProtocol.decryptEnvelope(
            masterSecret = VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            envelope = envelope
        )
        results += TestVectorResult(
            name = "AES-256-GCM Encryption/Decryption",
            passed = decrypted.payload.contentEquals(cmdPayload) && decrypted.transactionId == VECTOR_TX_ID,
            detail = "Envelope=${envelope.size}B Payload=${cmdPayload.size}B"
        )

        // 3. Authentication Tag Tamper Detection
        val tampered = envelope.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        val authFailed = try {
            CryptoProtocol.decryptEnvelope(VECTOR_MASTER_SECRET, CryptoProtocol.Direction.ANDROID_TO_ESP32, tampered)
            false
        } catch (_: AEADBadTagException) {
            true
        }
        results += TestVectorResult(
            name = "GCM Auth Tag Failure Detection",
            passed = authFailed,
            detail = if (authFailed) "Tampered tag rejected with AEADBadTagException" else "Tamper not rejected"
        )

        // 4. Header AAD Tampering Detection (txId modified)
        val aadTampered = envelope.copyOf()
        aadTampered[5] = (aadTampered[5].toInt() xor 0x01).toByte()
        val aadFailed = try {
            CryptoProtocol.decryptEnvelope(VECTOR_MASTER_SECRET, CryptoProtocol.Direction.ANDROID_TO_ESP32, aadTampered)
            false
        } catch (_: AEADBadTagException) {
            true
        }
        results += TestVectorResult(
            name = "AAD Header Integrity Check",
            passed = aadFailed,
            detail = if (aadFailed) "Modified TxID rejected by GCM AAD" else "AAD tamper not rejected"
        )

        // 5. Replay & Duplicate Transaction Guard
        val guard = ReplayGuard()
        val first = guard.checkAndRecordInbound(VECTOR_TX_ID, VECTOR_NONCE_96, byteArrayOf(1))
        val replayNonce = guard.checkAndRecordInbound(VECTOR_TX_ID + 1, VECTOR_NONCE_96)
        val dupTx = guard.checkAndRecordInbound(VECTOR_TX_ID, CryptoProtocol.generateNonce96())
        results += TestVectorResult(
            name = "Replay & Duplicate Transaction Guard",
            passed = first == ReplayStatus.ACCEPTED &&
                replayNonce == ReplayStatus.REPLAYED_NONCE &&
                dupTx == ReplayStatus.DUPLICATE_TRANSACTION,
            detail = "1st=$first, ReplayedNonce=$replayNonce, DupTx=$dupTx"
        )

        // 6. SMS GSM-7 Compact Framing & Segment Math
        val smsFrame = CryptoProtocol.encodeFrame(envelope)
        val est = SmsSegmentCalculator.analyze(smsFrame)
        results += TestVectorResult(
            name = "SMS GSM-7 Single-Segment Framing",
            passed = est.encoding == SmsSegmentCalculator.SmsEncoding.GSM_7 && est.segmentCount == 1,
            detail = "Frame=${smsFrame.length} chars (${est.encoding}, ${est.segmentCount} segment)"
        )

        // 7. Directional ACK Payload Codec & Matching
        val ackPayload = byteArrayOf(0x80.toByte(), 0x01, 0x00, 0x01)
        val ackEnv = CryptoProtocol.encryptEnvelope(
            masterSecret = VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
            messageType = CryptoProtocol.MessageType.ACK,
            transactionId = VECTOR_TX_ID,
            plaintextPayload = ackPayload
        )
        val decAck = CryptoProtocol.decryptEnvelope(
            masterSecret = VECTOR_MASTER_SECRET,
            direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
            envelope = ackEnv
        )
        val parsedAck = BinaryPayloadCodec.decodeResponse(decAck.payload) as? ControllerResponse.CommandAck
        results += TestVectorResult(
            name = "Directional ACK Decrypt & Match",
            passed = parsedAck != null && parsedAck.success && decAck.transactionId == VECTOR_TX_ID,
            detail = "Tx=${decAck.transactionId} Success=${parsedAck?.success}"
        )

        return results
    }
}
