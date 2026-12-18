# Smart SMS Control — Unified Communication, Security & ESP32 Firmware Specification

> **Authoritative Firmware Hardware Reference:** `v2.8.4_PinChange_InputStatus.ino`

---

## 1. Authoritative ESP32 Hardware Pinout
All hardware pin assignments match `v2.8.4_PinChange_InputStatus.ino` (`Esp32HardwareMap` in Android):

| Peripheral | Channel / Signal | ESP32 GPIO |
|---|---|---|
| **Relays (8 channels)** | Output 1 .. Output 8 | `27, 14, 13, 4, 18, 19, 23, 5` |
| **Inputs (4 channels)** | Input 1 .. Input 4 | `34, 35, 36, 39` |
| **Physical Touch Buttons (2)** | Button 1 .. Button 2 | `32, 33` |
| **Ultrasonic Sensor (`AJ-SR04M`)** | `TRIG` / `ECHO` | `TRIG = 25`, `ECHO = 26` |
| **I2C OLED Display** | `SDA` / `SCL` | `SDA = 21`, `SCL = 22` |
| **Wi-Fi SoftAP** | Exact Case-Sensitive SSID | `"SMART SMS CONTROL"` (`192.168.4.1:80`) |

---

## 2. Cryptographic Specification (Protocol v2)
- **AEAD Cipher:** `AES-256-GCM`
- **Nonce:** Unique `96-bit` (`12` bytes) per frame generated via CSPRNG (`SecureRandom` on Android, `esp_fill_random()` on ESP32). Never reuse `(key, nonce)`.
- **Auth Tag:** Full `128-bit` (`16` bytes) GCM authentication tag.
- **Operational Key Derivation (`HKDF-SHA256`, RFC 5869):**
  - `IKM`: `32`-byte provisioned Master Secret
  - `Salt`: `"SSCv2-HKDF-SALT"` (15 ASCII bytes)
  - `K_A2E` (Android -> ESP32): `Info = "SSCv2-A2E"` (9 ASCII bytes), length `32` bytes
  - `K_E2A` (ESP32 -> Android): `Info = "SSCv2-E2A"` (9 ASCII bytes), length `32` bytes
- **Provisioning Key Derivation (`HKDF-SHA256`, RFC 5869):**
  - `IKM`: UTF-8 bytes of the controller device password (default `"12345678"` or user-changed password)
  - `Salt`: `"SSCv2-PROV-SALT"` (15 ASCII bytes)
  - `Info`: `"SSCv2-PROV"` (10 ASCII bytes)
  - `K_prov`: `32` bytes (`256-bit`), used ONLY on local transports (Bluetooth Classic SPP / local Wi-Fi SoftAP) to encrypt/authenticate `PROV_REQ (0x04)`.

---

## 3. Binary Message Envelope (Big-Endian)
| Offset | Size | Field | AAD Authenticated? |
|---|---|---|---|
| `0` | 1 byte | `version` (`0x02`) | Yes |
| `1` | 1 byte | `msgType` (`0x01`=CMD, `0x02`=ACK, `0x03`=ERR, `0x04`=PROV_REQ, `0x05`=PROV_ACK, `0x06`=HIST_REQ, `0x07`=HIST_RSP) | Yes |
| `2..5` | 4 bytes | `transactionId` (`uint32` Big-Endian) | Yes |
| `6..17` | 12 bytes | `nonce` (`96-bit`) | GCM IV |
| `18..18+N-1` | N bytes | `ciphertext` | Encrypted |
| `last 16B` | 16 bytes | `authTag` (`128-bit`) | GCM Tag |

- **AAD (6 bytes):** Raw header bytes `[0..5]`.
- **Minimum Envelope Size:** `6 + 12 + 16 = 34` bytes.

---

## 4. Command & Response Binary Payloads (Big-Endian)

### 4.1 Android -> ESP32 Commands (`CMD = 0x01`, `HIST_REQ = 0x06`, `PROV_REQ = 0x04`)
| Opcode | Command | Payload Layout |
|---|---|---|
| `0x00` | `PingAuth` | `[0x00, 0x01]` |
| `0x01` | `SetOutput` (indefinite) | `[0x01, outputIndex(0..7), state(0\|1)]` |
| `0x02` | `SetOutput` (timed) | `[0x02, outputIndex(0..7), state(0\|1), durationSec(uint32)]` |
| `0x03` | `SetOutputSchedule` | `[0x03, outIdx, flags(bit0=cycle,bit1=daily,bit2=timedOn,bit3=timedOff), cycleOnSec(u32), cycleOffSec(u32), weeklyMask(u8), monthlyMask(u32), onH(u8), onM(u8), offH(u8), offM(u8), timedSec(u32)]` (24 bytes) |
| `0x10` | `RequestStatus` | `[0x10]` |
| `0x11` | `RequestHistory` | `[0x11, sinceEpochSec(uint32)]` (`msgType = HIST_REQ 0x06`) |
| `0x20` | `ChangeDevicePassword` | `[0x20, curLen(u8), curAscii..., newLen(u8), newAscii...]` |
| `0x21` | `SetSimPin` | `[0x21, pinLen(u8), pinAscii...]` |
| `0x22` | `UpdateAuthorizedNumber` | `[0x22, add(0\|1), numLen(u8), numAscii...]` |
| `0x23` | `SetSecurityArmed` | `[0x23, armed(0\|1)]` |
| `0x30` | `UpdatePoolConfig` | `[0x30, lenCm(u16), widCm(u16), depthCm(u16), overflowCm(u16)]` |
| `0x40` | `ProvisionMasterKey` | `[0x40, sha256Prefix(4B), masterKey(32B)]` (`msgType = PROV_REQ 0x04`, encrypted with `K_prov`) |

### 4.2 ESP32 -> Android Responses (`ACK = 0x02`, `ERR = 0x03`, `PROV_ACK = 0x05`, `HIST_RSP = 0x07`)
| Tag | Response | Payload Layout |
|---|---|---|
| `0x80` | `CommandAck` | `[0x80, success(0\|1), errorCode(u8), outputMask(u8 or 0xFF), optionalUtf8Detail...]` |
| `0x81` | `StatusSnapshot` | `[0x81, outputMask(u8), inputMask(u8), gsmCsq(u8), flags(bit0=simReady, bit1=armed), poolDistanceCm(int16, <0 if invalid), 8 x timerRemainingSec(uint16)]` |
| `0x82` | `EspHistoryBatch` | `[0x82, count(u8), count x { epochSec(u32), outputIndex(u8 0..7), stateByte(bit0=on, bit1..2=source: 0=SMS,1=BT,2=WIFI,3=BTN) }]` |
| `0x83` | `ProvisionAck` | `[0x83, success(0\|1), sha256Prefix(4B), optionalUtf8Detail...]` (`msgType = PROV_ACK 0x05`, **encrypted with `K_E2A` derived from the newly provisioned Master Secret**) |

---

## 5. Authenticated Local Key Provisioning (`PROV_REQ` / `PROV_ACK`)
1. Android generates a 32-byte CSPRNG Master Secret `M`.
2. Android computes `prefix = SHA-256(M)[0..3]` and encrypts `[0x40, prefix, M]` using `K_prov` (`HKDF-SHA256(devicePassword, "SSCv2-PROV-SALT", "SSCv2-PROV")`) with `msgType = PROV_REQ (0x04)`.
3. Android sends the `S2:` frame strictly over a **local** authenticated transport (**Bluetooth Classic SPP** or **Wi-Fi SoftAP `SMART SMS CONTROL`**). Never over SMS.
4. ESP32 decrypts `PROV_REQ` with its stored password-derived `K_prov`, verifies `SHA-256(M)[0..3] == prefix`, persists `M` in NVS, derives `K_A2E` and `K_E2A` from `M`, and replies with `PROV_ACK (0x05)` (`[0x83, 0x01, prefix, "OK"]`) encrypted under the **new `K_E2A`**.
5. Android decrypts `PROV_ACK` using the new `K_E2A` and checks `prefix` equality before marking `isDeviceProvisioned = true`.

---

## 6. Transport Framing & Behavior

### 6.1 Cellular SMS (Direct `SmsManager` + Automatic `SMS_RECEIVED`)
- **Frame Encoding:** `"S2:" + Base64URL_NoPad(envelope)` (pure GSM-7 ASCII; a 3-byte `SetOutput` command produces a 37-byte envelope = 50 Base64URL chars + `"S2:"` = **53 GSM-7 characters = 1 SMS segment**).
- **Android Outbound:** Uses `SmsManager.createForSubscriptionId(subId)` (`SubscriptionManager` slot 1/2 selection or single-SIM auto-select), never `ACTION_SENDTO`. Uses `PendingIntent` (`ACTION_SMS_SENT`, `ACTION_SMS_DELIVERED`) for carrier tracking.
- **Android Inbound:** `SmsInboundReceiver` inspects `SMS_RECEIVED` PDUs, ignores non-`S2:` personal messages immediately, verifies AES-256-GCM tag (`K_E2A`), checks `ReplayGuard`, matches `transactionId`, and persists multi-SIM + execution telemetry to Room.

### 6.2 Bluetooth Classic SPP
- **RFCOMM UUID:** Standard SPP `00001101-0000-1000-8000-00805F9B34FB` (no BLE).
- **Wire Framing:** `"S2:" + Base64URL_NoPad(envelope) + "\n"`
- **Chunk Handling:** Both Android (`SppFrameAccumulator`) and ESP32 accumulate bytes until `\n` to handle arbitrary RFCOMM packet splits or coalesced frames.

### 6.3 Local Wi-Fi SoftAP
- **Required SSID:** `"SMART SMS CONTROL"` (exact uppercase match)
- **Endpoint:** `POST http://192.168.4.1/api/v2/cmd` (`Content-Type: application/json`)
- **Request & Response JSON:** `{"v":2,"frame":"S2:<Base64URL_NoPad>"}`
- **Android Routing:** Uses `WifiNetworkSpecifier` (`ConnectivityManager.requestNetwork`) without `NET_CAPABILITY_INTERNET`, scoped strictly to ESP32 socket factories so phone mobile data stays undisturbed.

### 6.4 Auto Mode Fallback
- Tries Bluetooth Classic SPP + authenticated `PingAuth` handshake within `bluetoothTimeoutSec` (default `10s`).
- If BT fails or times out, switches automatically to local Wi-Fi `"SMART SMS CONTROL"`.
- **Never** falls back silently to paid cellular SMS.

---

## 7. Deterministic Test Vectors (Cross-Platform Verification)
- **Master Secret (256-bit):** `00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff`
- **Transaction ID:** `1234` (`0x000004D2`)
- **Nonce (96-bit):** `a1b2c3d4e5f60708090a0b0c`
- **Payload (`SetOutput 1 ON`):** `01 00 01`
- Verified automatically in `CryptoAndProtocolTest.kt` and in-app **DiagnosticsScreen**.

---

## 8. ESP32 Firmware Implementation Checklist
1. Preserve exact `v2.8.4_PinChange_InputStatus.ino` pinout (Relays `27,14,13,4,18,19,23,5`; Inputs `34,35,36,39`; Touch buttons `32,33`; Ultrasonic `TRIG=25, ECHO=26`; OLED `SDA=21, SCL=22`).
2. Integrate `mbedtls_gcm` (AES-256-GCM) and `mbedtls_md` HKDF-SHA256 using the 6-byte AAD header (`version`, `msgType`, `txId`), `SSCv2-HKDF-SALT`, `SSCv2-A2E`, `SSCv2-E2A`, `SSCv2-PROV-SALT`, `SSCv2-PROV`.
3. Implement `PROV_REQ (0x04)` handler over Bluetooth SPP & Wi-Fi HTTP only, store Master Secret in NVS, and respond with `PROV_ACK (0x05)` (`0x83`) encrypted under `K_E2A`.
4. Persist NVS replay cache `(lastTxIds, seenNonces, cachedAckFrames)` so retried/delayed SMS commands return the cached ACK without re-toggling relays.
5. Host `BluetoothSerial` SPP line parser (`S2:...\n`), Wi-Fi SoftAP SSID `"SMART SMS CONTROL"` (`POST /api/v2/cmd`), and SIM800 `S2:` SMS sender/receiver while keeping `LegacyStatusParser` compatibility if needed.
