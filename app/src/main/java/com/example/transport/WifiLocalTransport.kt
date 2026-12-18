package com.example.transport

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import com.example.protocol.Esp32HardwareMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

@Serializable
data class WifiFrameEnvelopeJson(
    val v: Int = 2,
    val frame: String
)

/**
 * Real local Wi-Fi AP transport connecting exclusively to SSID "SMART SMS CONTROL".
 * No internet connection is required or used.
 */
class WifiLocalTransport(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val json = Json { ignoreUnknownKeys = true }
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var boundNetwork: Network? = null
    private var httpClient: OkHttpClient? = null

    fun isWifiEnabled(): Boolean = wifiManager?.isWifiEnabled == true

    fun isConnected(): Boolean = boundNetwork != null && httpClient != null

    suspend fun connectToControllerAp(
        passphrase: String,
        timeoutMs: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        disconnect()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val specifierBuilder = WifiNetworkSpecifier.Builder()
                .setSsid(Esp32HardwareMap.WIFI_REQUIRED_SSID)
            if (passphrase.length >= 8) {
                specifierBuilder.setWpa2Passphrase(passphrase)
            }
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifierBuilder.build())
                .build()

            val networkResult = withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Result<Network>> { cont ->
                    val cb = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            if (cont.isActive) cont.resume(Result.success(network))
                        }

                        override fun onUnavailable() {
                            if (cont.isActive) {
                                cont.resume(Result.failure(IllegalStateException("SSID '${Esp32HardwareMap.WIFI_REQUIRED_SSID}' unavailable")))
                            }
                        }
                    }
                    networkCallback = cb
                    connectivityManager.requestNetwork(request, cb)
                    cont.invokeOnCancellation {
                        runCatching { connectivityManager.unregisterNetworkCallback(cb) }
                    }
                }
            }

            if (networkResult == null) {
                disconnect()
                return@withContext Result.failure(
                    IllegalStateException("Wi-Fi timeout after ${timeoutMs / 1000}s connecting to '${Esp32HardwareMap.WIFI_REQUIRED_SSID}'")
                )
            }
            val network = networkResult.getOrElse {
                disconnect()
                return@withContext Result.failure(it)
            }

            boundNetwork = network
            httpClient = OkHttpClient.Builder()
                .socketFactory(network.socketFactory)
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()

            return@withContext Result.success(Esp32HardwareMap.WIFI_REQUIRED_SSID)
        } else {
            // Android 7-9: user connects to SSID "SMART SMS CONTROL" via Wi-Fi settings; verify active local link
            val activeWifi = connectivityManager.allNetworks.firstOrNull { net ->
                connectivityManager.getNetworkCapabilities(net)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } ?: return@withContext Result.failure(
                IllegalStateException("Please connect phone Wi-Fi to '${Esp32HardwareMap.WIFI_REQUIRED_SSID}' and retry")
            )
            boundNetwork = activeWifi
            httpClient = OkHttpClient.Builder()
                .socketFactory(activeWifi.socketFactory)
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
            return@withContext Result.success(Esp32HardwareMap.WIFI_REQUIRED_SSID)
        }
    }

    suspend fun sendFrame(frame: String): Result<String> = withContext(Dispatchers.IO) {
        val client = httpClient ?: return@withContext Result.failure(
            IllegalStateException("Wi-Fi link to '${Esp32HardwareMap.WIFI_REQUIRED_SSID}' is not active")
        )
        return@withContext runCatching {
            val payloadJson = json.encodeToString(WifiFrameEnvelopeJson(v = 2, frame = frame))
            val url = "http://${Esp32HardwareMap.DEFAULT_ESP32_WIFI_IP}:${Esp32HardwareMap.DEFAULT_ESP32_WIFI_PORT}/api/v2/cmd"
            val request = Request.Builder()
                .url(url)
                .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty().trim()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("ESP32 HTTP ${resp.code}: $body")
                }
                if (body.startsWith("{")) {
                    json.decodeFromString<WifiFrameEnvelopeJson>(body).frame
                } else {
                    body
                }
            }
        }
    }

    fun disconnect() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        boundNetwork = null
        httpClient = null
    }
}
