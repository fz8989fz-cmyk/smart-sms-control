package com.example.security

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Unified Cryptographic Protocol v2 for Android <-> ESP32 Smart SMS Controller.
 *
 * Binary Envelope Layout (Big-Endian):
 *   [0]      Protocol Version (1 byte)  = 0x02
 *   [1]      Message Type     (1 byte)  = 0x01..0x07
 *   [2..5]   Transaction ID   (4 bytes) = uint32
 *   --- Above 6 bytes are authenticated as AES-GCM AAD ---
 *   [6..17]  Nonce            (12 bytes = 96-bit)
 *   [18..N]  Ciphertext       (variable length)
 *   [N+1..N+16] GCM Auth Tag  (16 bytes = 128-bit)
 *
 * Transport Encodings:
 *   SMS:       "S2:" + Base64URL_NoPad(envelope)   (pure GSM-7 ASCII)
 *   Bluetooth: "S2:" + Base64URL_NoPad(envelope) + "\n"
 *   Wi-Fi:     JSON {"v":2,"frame":"S2:" + Base64URL_NoPad(envelope)}
 */
object CryptoProtocol {
    const val PROTOCOL_VERSION: Byte = 0x02
    const val NONCE_SIZE = 12
    const val TAG_SIZE_BYTES = 16
    const val TAG_SIZE_BITS = 128
    const val HEADER_SIZE = 6
    const val MIN_ENVELOPE_SIZE = HEADER_SIZE + NONCE_SIZE + TAG_SIZE_BYTES
    const val SMS_PREFIX = "S2:"

    val LABEL_A2E = "SSCv2-A2E".toByteArray(Charsets.US_ASCII)
    val LABEL_E2A = "SSCv2-E2A".toByteArray(Charsets.US_ASCII)
    val LABEL_PROV = "SSCv2-PROV".toByteArray(Charsets.US_ASCII)

    private val secureRandom = SecureRandom()

    enum class MessageType(val code: Byte) {
        CMD(0x01),
        ACK(0x02),
        ERR(0x03),
        PROV_REQ(0x04),
        PROV_ACK(0x05),
        HIST_REQ(0x06),
        HIST_RSP(0x07);

        companion object {
            fun fromCode(code: Byte): MessageType? = entries.firstOrNull { it.code == code }
        }
    }

    enum class Direction {
        ANDROID_TO_ESP32,
        ESP32_TO_ANDROID,
        PROVISIONING
    }

    data class DecodedEnvelope(
        val version: Byte,
        val messageType: MessageType,
        val transactionId: Long,
        val nonce: ByteArray,
        val payload: ByteArray
    )

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray?, info: ByteArray, outputLen: Int = 32): ByteArray {
        require(ikm.isNotEmpty()) { "IKM must not be empty" }
        val effectiveSalt = if (salt == null || salt.isEmpty()) ByteArray(32) else salt
        // Extract: PRK = HMAC-SHA256(salt, IKM)
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = extractMac.doFinal(ikm)

        // Expand
        val okm = ByteArray(outputLen)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < outputLen) {
            val expandMac = Mac.getInstance("HmacSHA256")
            expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
            expandMac.update(t)
            expandMac.update(info)
            expandMac.update(counter.toByte())
            t = expandMac.doFinal()
            val copyLen = minOf(t.size, outputLen - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter++
        }
        return okm
    }

    fun deriveDirectionalKey(masterSecret: ByteArray, direction: Direction): ByteArray {
        require(masterSecret.size == 32) { "Master secret must be 256 bits (32 bytes)" }
        val info = when (direction) {
            Direction.ANDROID_TO_ESP32 -> LABEL_A2E
            Direction.ESP32_TO_ANDROID -> LABEL_E2A
            Direction.PROVISIONING -> LABEL_PROV
        }
        // Salt binds protocol version explicitly
        val salt = "SSCv2-HKDF-SALT".toByteArray(Charsets.US_ASCII)
        return hkdfSha256(masterSecret, salt, info, 32)
    }

    /**
     * Derives the 256-bit authenticated provisioning key from the shared controller device password
     * (e.g., default "12345678" or user-configured password) for local PROV_REQ exchange.
     */
    fun deriveProvisioningKey(devicePassword: String): ByteArray {
        require(devicePassword.isNotEmpty()) { "Device password must not be empty" }
        val ikm = devicePassword.toByteArray(Charsets.UTF_8)
        val salt = "SSCv2-PROV-SALT".toByteArray(Charsets.US_ASCII)
        return hkdfSha256(ikm, salt, LABEL_PROV, 32)
    }

    fun keyDigestPrefix(masterSecret: ByteArray): ByteArray {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(masterSecret)
        return digest.copyOfRange(0, 4)
    }

    fun encryptProvisioningEnvelope(
        devicePassword: String,
        transactionId: Long,
        plaintextPayload: ByteArray,
        explicitNonce: ByteArray? = null
    ): ByteArray {
        val provKey = deriveProvisioningKey(devicePassword)
        return encryptEnvelope(
            masterSecret = provKey,
            direction = Direction.PROVISIONING,
            messageType = MessageType.PROV_REQ,
            transactionId = transactionId,
            plaintextPayload = plaintextPayload,
            explicitNonce = explicitNonce
        )
    }

    fun decryptProvisioningEnvelope(
        devicePassword: String,
        envelope: ByteArray
    ): DecodedEnvelope {
        val provKey = deriveProvisioningKey(devicePassword)
        return decryptEnvelope(
            masterSecret = provKey,
            direction = Direction.PROVISIONING,
            envelope = envelope
        )
    }

    fun generateNonce96(): ByteArray {
        val nonce = ByteArray(NONCE_SIZE)
        secureRandom.nextBytes(nonce)
        return nonce
    }

    fun buildHeader(version: Byte, msgType: MessageType, transactionId: Long): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        buf.put(version)
        buf.put(msgType.code)
        buf.putInt(transactionId.toInt())
        return buf.array()
    }

    fun encryptEnvelope(
        masterSecret: ByteArray,
        direction: Direction,
        messageType: MessageType,
        transactionId: Long,
        plaintextPayload: ByteArray,
        explicitNonce: ByteArray? = null
    ): ByteArray {
        val key = deriveDirectionalKey(masterSecret, direction)
        val nonce = explicitNonce ?: generateNonce96()
        require(nonce.size == NONCE_SIZE) { "Nonce must be 96 bits (12 bytes)" }

        val header = buildHeader(PROTOCOL_VERSION, messageType, transactionId)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_SIZE_BITS, nonce)
        )
        cipher.updateAAD(header)
        val cipherAndTag = cipher.doFinal(plaintextPayload)

        val envelope = ByteArray(HEADER_SIZE + NONCE_SIZE + cipherAndTag.size)
        System.arraycopy(header, 0, envelope, 0, HEADER_SIZE)
        System.arraycopy(nonce, 0, envelope, HEADER_SIZE, NONCE_SIZE)
        System.arraycopy(cipherAndTag, 0, envelope, HEADER_SIZE + NONCE_SIZE, cipherAndTag.size)
        return envelope
    }

    fun decryptEnvelope(
        masterSecret: ByteArray,
        direction: Direction,
        envelope: ByteArray
    ): DecodedEnvelope {
        require(envelope.size >= MIN_ENVELOPE_SIZE) { "Envelope too short: ${envelope.size}" }
        val version = envelope[0]
        require(version == PROTOCOL_VERSION) { "Unsupported protocol version: $version" }
        val msgType = MessageType.fromCode(envelope[1])
            ?: throw IllegalArgumentException("Unknown message type: ${envelope[1]}")

        val txId = ByteBuffer.wrap(envelope, 2, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        val header = envelope.copyOfRange(0, HEADER_SIZE)
        val nonce = envelope.copyOfRange(HEADER_SIZE, HEADER_SIZE + NONCE_SIZE)
        val cipherAndTag = envelope.copyOfRange(HEADER_SIZE + NONCE_SIZE, envelope.size)

        val key = deriveDirectionalKey(masterSecret, direction)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_SIZE_BITS, nonce)
        )
        cipher.updateAAD(header)
        val plaintext = cipher.doFinal(cipherAndTag)

        return DecodedEnvelope(
            version = version,
            messageType = msgType,
            transactionId = txId,
            nonce = nonce,
            payload = plaintext
        )
    }

    fun encodeFrame(envelope: ByteArray): String {
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(envelope)
        return SMS_PREFIX + b64
    }

    fun decodeFrame(frame: String): ByteArray {
        val trimmed = frame.trim()
        require(trimmed.startsWith(SMS_PREFIX)) { "Missing S2: frame prefix" }
        val b64 = trimmed.removePrefix(SMS_PREFIX)
        return Base64.getUrlDecoder().decode(b64)
    }

    fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim().replace(" ", "")
        require(clean.length % 2 == 0) { "Hex length must be even" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

class ReplayGuard(private val maxEntries: Int = 512) {
    private val seenNonces = LinkedHashSet<String>()
    private val seenTransactions = LinkedHashMap<Long, ByteArray>()

    @Synchronized
    fun checkAndRecordInbound(transactionId: Long, nonce: ByteArray, responseBytes: ByteArray? = null): ReplayStatus {
        val nonceHex = CryptoProtocol.bytesToHex(nonce)
        if (seenNonces.contains(nonceHex)) {
            return ReplayStatus.REPLAYED_NONCE
        }
        val previous = seenTransactions[transactionId]
        if (previous != null) {
            return ReplayStatus.DUPLICATE_TRANSACTION
        }

        if (seenNonces.size >= maxEntries) {
            val first = seenNonces.first()
            seenNonces.remove(first)
        }
        seenNonces.add(nonceHex)

        if (responseBytes != null) {
            if (seenTransactions.size >= maxEntries) {
                val oldestKey = seenTransactions.keys.first()
                seenTransactions.remove(oldestKey)
            }
            seenTransactions[transactionId] = responseBytes
        }
        return ReplayStatus.ACCEPTED
    }

    @Synchronized
    fun getCachedResult(transactionId: Long): ByteArray? = seenTransactions[transactionId]

    @Synchronized
    fun clear() {
        seenNonces.clear()
        seenTransactions.clear()
    }
}

enum class ReplayStatus {
    ACCEPTED,
    REPLAYED_NONCE,
    DUPLICATE_TRANSACTION
}
