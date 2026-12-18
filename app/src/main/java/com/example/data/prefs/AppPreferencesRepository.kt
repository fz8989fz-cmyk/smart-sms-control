package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.i18n.AppLanguage
import com.example.protocol.Esp32HardwareMap
import com.example.security.CryptoProtocol
import com.example.security.KeystoreManager
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_sms_settings")

@Serializable
data class PoolConfig(
    val lengthMeters: Float = 6.0f,
    val widthMeters: Float = 2.0f,
    val depthMeters: Float = 2.0f,
    val overflowBelowEdgeCm: Int = 11
) {
    val maxWaterHeightCm: Float
        get() = (depthMeters * 100f - overflowBelowEdgeCm).coerceAtLeast(10f)
}

data class AppSettings(
    val setupCompleted: Boolean = false,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val deviceName: String = "Smart SMS Controller",
    val devicePhoneNumber: String = "",
    val userPhoneNumber: String = "",
    val bluetoothDeviceAddress: String = "",
    val bluetoothDeviceName: String = "",
    val bluetoothTimeoutSec: Int = 10,
    val wifiTimeoutSec: Int = 12,
    val smsTimeoutSec: Int = 90,
    val appLockEnabled: Boolean = false,
    val autoLockMinutes: Int = 2,
    val lastTransactionCounter: Long = 100L,
    val poolConfig: PoolConfig = PoolConfig(),
    val authorizedNumbers: List<String> = emptyList(),
    val isDefaultPasswordActive: Boolean = true,
    val hasMasterSecret: Boolean = false,
    val isDeviceProvisioned: Boolean = false,
    val hasAppPin: Boolean = false,
    val preferredSimSubscriptionId: Int? = null,
    val smsCostPerSegment: Float = 0.0f
)

class AppPreferencesRepository(
    private val context: Context,
    private val keystore: KeystoreManager
) {
    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val DEVICE_PHONE = stringPreferencesKey("device_phone")
        val USER_PHONE = stringPreferencesKey("user_phone")
        val BT_MAC = stringPreferencesKey("bt_mac")
        val BT_NAME = stringPreferencesKey("bt_name")
        val BT_TIMEOUT = intPreferencesKey("bt_timeout_sec")
        val WIFI_TIMEOUT = intPreferencesKey("wifi_timeout_sec")
        val SMS_TIMEOUT = intPreferencesKey("sms_timeout_sec")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val AUTO_LOCK_MIN = intPreferencesKey("auto_lock_minutes")
        val TX_COUNTER = longPreferencesKey("tx_counter")
        val POOL_LENGTH = floatPreferencesKey("pool_length_m")
        val POOL_WIDTH = floatPreferencesKey("pool_width_m")
        val POOL_DEPTH = floatPreferencesKey("pool_depth_m")
        val POOL_OVERFLOW_CM = intPreferencesKey("pool_overflow_cm")
        val AUTH_NUMBERS = stringPreferencesKey("authorized_numbers")
        val PREFERRED_SIM_SUB_ID = intPreferencesKey("preferred_sim_sub_id")
        val SMS_COST_PER_SEGMENT = floatPreferencesKey("sms_cost_per_segment")
        val IS_DEVICE_PROVISIONED = booleanPreferencesKey("is_device_provisioned")

        // Encrypted blobs protected by Android Keystore
        val ENC_MASTER_SECRET = stringPreferencesKey("enc_master_secret")
        val ENC_DEVICE_PASSWORD = stringPreferencesKey("enc_device_password")
        val ENC_SIM_PIN = stringPreferencesKey("enc_sim_pin")
        val ENC_WIFI_PASSWORD = stringPreferencesKey("enc_wifi_password")
        val PIN_SALT = stringPreferencesKey("app_pin_salt")
        val PIN_HASH = stringPreferencesKey("app_pin_hash")
        val DEFAULT_PWD_FLAG = booleanPreferencesKey("is_default_password")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] } ?: AppLanguage.ENGLISH
        val theme = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM
        val authNums = prefs[Keys.AUTH_NUMBERS]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        val hasSecret = !prefs[Keys.ENC_MASTER_SECRET].isNullOrEmpty()

        AppSettings(
            setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            language = lang,
            themeMode = theme,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            deviceName = prefs[Keys.DEVICE_NAME] ?: "Smart SMS Controller",
            devicePhoneNumber = prefs[Keys.DEVICE_PHONE] ?: "",
            userPhoneNumber = prefs[Keys.USER_PHONE] ?: "",
            bluetoothDeviceAddress = prefs[Keys.BT_MAC] ?: "",
            bluetoothDeviceName = prefs[Keys.BT_NAME] ?: "",
            bluetoothTimeoutSec = prefs[Keys.BT_TIMEOUT] ?: 10,
            wifiTimeoutSec = prefs[Keys.WIFI_TIMEOUT] ?: 12,
            smsTimeoutSec = prefs[Keys.SMS_TIMEOUT] ?: 90,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            autoLockMinutes = prefs[Keys.AUTO_LOCK_MIN] ?: 2,
            lastTransactionCounter = prefs[Keys.TX_COUNTER] ?: 100L,
            poolConfig = PoolConfig(
                lengthMeters = prefs[Keys.POOL_LENGTH] ?: 6.0f,
                widthMeters = prefs[Keys.POOL_WIDTH] ?: 2.0f,
                depthMeters = prefs[Keys.POOL_DEPTH] ?: 2.0f,
                overflowBelowEdgeCm = prefs[Keys.POOL_OVERFLOW_CM] ?: 11
            ),
            authorizedNumbers = authNums,
            isDefaultPasswordActive = prefs[Keys.DEFAULT_PWD_FLAG] ?: true,
            hasMasterSecret = hasSecret,
            isDeviceProvisioned = (prefs[Keys.IS_DEVICE_PROVISIONED] ?: false) && hasSecret,
            hasAppPin = !prefs[Keys.PIN_HASH].isNullOrEmpty(),
            preferredSimSubscriptionId = prefs[Keys.PREFERRED_SIM_SUB_ID],
            smsCostPerSegment = prefs[Keys.SMS_COST_PER_SEGMENT] ?: 0.0f
        )
    }

    suspend fun getSettingsOnce(): AppSettings = settingsFlow.first()

    suspend fun nextTransactionId(): Long {
        var assigned = 101L
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.TX_COUNTER] ?: 100L
            assigned = current + 1L
            prefs[Keys.TX_COUNTER] = assigned
        }
        return assigned
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setSetupCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.SETUP_COMPLETED] = completed }
    }

    suspend fun saveDeviceInfo(name: String, devicePhone: String, userPhone: String) {
        context.dataStore.edit {
            it[Keys.DEVICE_NAME] = name.trim().ifEmpty { "Smart SMS Controller" }
            it[Keys.DEVICE_PHONE] = devicePhone.trim()
            it[Keys.USER_PHONE] = userPhone.trim()
        }
    }

    suspend fun saveBluetoothDevice(address: String, name: String) {
        context.dataStore.edit {
            it[Keys.BT_MAC] = address
            it[Keys.BT_NAME] = name
        }
    }

    suspend fun saveTimeouts(btSec: Int, wifiSec: Int, smsSec: Int) {
        context.dataStore.edit {
            it[Keys.BT_TIMEOUT] = btSec.coerceIn(3, 60)
            it[Keys.WIFI_TIMEOUT] = wifiSec.coerceIn(3, 60)
            it[Keys.SMS_TIMEOUT] = smsSec.coerceIn(15, 300)
        }
    }

    suspend fun savePoolConfig(config: PoolConfig) {
        context.dataStore.edit {
            it[Keys.POOL_LENGTH] = config.lengthMeters.coerceIn(0.5f, 100f)
            it[Keys.POOL_WIDTH] = config.widthMeters.coerceIn(0.5f, 100f)
            it[Keys.POOL_DEPTH] = config.depthMeters.coerceIn(0.3f, 20f)
            it[Keys.POOL_OVERFLOW_CM] = config.overflowBelowEdgeCm.coerceIn(1, 100)
        }
    }

    suspend fun saveAuthorizedNumbers(numbers: List<String>) {
        context.dataStore.edit {
            it[Keys.AUTH_NUMBERS] = numbers.distinct().joinToString(",")
        }
    }

    suspend fun setPreferredSimSubscriptionId(subId: Int?) {
        context.dataStore.edit {
            if (subId == null) it.remove(Keys.PREFERRED_SIM_SUB_ID)
            else it[Keys.PREFERRED_SIM_SUB_ID] = subId
        }
    }

    suspend fun setSmsCostPerSegment(cost: Float) {
        context.dataStore.edit {
            it[Keys.SMS_COST_PER_SEGMENT] = cost.coerceAtLeast(0f)
        }
    }

    suspend fun saveMasterSecret(secret: ByteArray, verifiedWithDevice: Boolean = false) {
        require(secret.size == 32) { "Master secret must be 32 bytes" }
        val encrypted = keystore.encryptBytes(secret)
        context.dataStore.edit {
            it[Keys.ENC_MASTER_SECRET] = encrypted
            it[Keys.IS_DEVICE_PROVISIONED] = verifiedWithDevice
        }
    }

    suspend fun getMasterSecret(): ByteArray? {
        val prefs = context.dataStore.data.first()
        val blob = prefs[Keys.ENC_MASTER_SECRET] ?: return null
        if (blob.isEmpty()) return null
        return runCatching { keystore.decryptBytes(blob) }.getOrNull()
    }

    suspend fun saveDevicePassword(password: String) {
        val encrypted = keystore.encryptSecret(password)
        context.dataStore.edit {
            it[Keys.ENC_DEVICE_PASSWORD] = encrypted
            it[Keys.DEFAULT_PWD_FLAG] = (password == Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD)
        }
    }

    suspend fun getDevicePassword(): String {
        val prefs = context.dataStore.data.first()
        val blob = prefs[Keys.ENC_DEVICE_PASSWORD] ?: return Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD
        if (blob.isEmpty()) return Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD
        return runCatching { keystore.decryptSecret(blob) }
            .getOrDefault(Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD)
    }

    suspend fun saveSimPin(pin: String) {
        val encrypted = if (pin.isEmpty()) "" else keystore.encryptSecret(pin)
        context.dataStore.edit { it[Keys.ENC_SIM_PIN] = encrypted }
    }

    suspend fun getSimPin(): String {
        val prefs = context.dataStore.data.first()
        val blob = prefs[Keys.ENC_SIM_PIN] ?: return ""
        if (blob.isEmpty()) return ""
        return runCatching { keystore.decryptSecret(blob) }.getOrDefault("")
    }

    suspend fun saveWifiPassword(password: String) {
        val encrypted = if (password.isEmpty()) "" else keystore.encryptSecret(password)
        context.dataStore.edit { it[Keys.ENC_WIFI_PASSWORD] = encrypted }
    }

    suspend fun getWifiPassword(): String {
        val prefs = context.dataStore.data.first()
        val blob = prefs[Keys.ENC_WIFI_PASSWORD] ?: return ""
        if (blob.isEmpty()) return ""
        return runCatching { keystore.decryptSecret(blob) }.getOrDefault("")
    }

    suspend fun configureAppLock(enabled: Boolean, autoLockMinutes: Int, newPin: String? = null) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APP_LOCK_ENABLED] = enabled
            prefs[Keys.AUTO_LOCK_MIN] = autoLockMinutes.coerceIn(0, 30)
            if (!newPin.isNullOrBlank()) {
                val salt = keystore.generateRandomHex(16)
                prefs[Keys.PIN_SALT] = salt
                prefs[Keys.PIN_HASH] = keystore.hashPin(newPin, salt)
            }
        }
    }

    suspend fun verifyAppPin(pin: String): Boolean {
        val prefs = context.dataStore.data.first()
        val salt = prefs[Keys.PIN_SALT] ?: return false
        val expected = prefs[Keys.PIN_HASH] ?: return false
        return keystore.hashPin(pin, salt) == expected
    }

    suspend fun getMasterKeyFingerprint(): String {
        val key = getMasterSecret() ?: return "Not Provisioned"
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(key)
        return CryptoProtocol.bytesToHex(digest).take(16).uppercase().chunked(4).joinToString("-")
    }
}
