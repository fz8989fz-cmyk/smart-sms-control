package com.example.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Stateful newline-delimited SPP frame accumulator handling partial reads and multiple frames in one chunk.
 */
class SppFrameAccumulator {
    private val buffer = StringBuilder()

    @Synchronized
    fun appendChunk(bytes: ByteArray, length: Int): List<String> {
        if (length <= 0) return emptyList()
        buffer.append(String(bytes, 0, length, Charsets.UTF_8))
        val completeLines = mutableListOf<String>()
        while (true) {
            val nlIndex = buffer.indexOf("\n")
            if (nlIndex < 0) break
            val line = buffer.substring(0, nlIndex).trim('\r', ' ', '\t')
            buffer.delete(0, nlIndex + 1)
            if (line.isNotEmpty()) {
                completeLines.add(line)
            }
        }
        return completeLines
    }

    @Synchronized
    fun clear() {
        buffer.setLength(0)
    }
}

/**
 * Real Android Bluetooth Classic SPP / RFCOMM transport (BLE is never used).
 */
class BluetoothSppTransport(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _pairedDevices = MutableStateFlow<List<BluetoothDeviceInfo>>(emptyList())
    val pairedDevices: StateFlow<List<BluetoothDeviceInfo>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<BluetoothDeviceInfo>>(emptyList())
    val discoveredDevices: StateFlow<List<BluetoothDeviceInfo>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val ioMutex = Mutex()
    private val readerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var readerJob: Job? = null
    private val lineChannel = Channel<String>(capacity = 64)
    private val accumulator = SppFrameAccumulator()

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private var discoveryReceiver: BroadcastReceiver? = null

    fun isBluetoothSupported(): Boolean = adapter != null
    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val btAdapter = adapter ?: return
        val list = runCatching {
            btAdapter.bondedDevices.orEmpty().map { dev ->
                BluetoothDeviceInfo(
                    name = dev.name ?: "ESP32 Controller",
                    address = dev.address,
                    isBonded = true
                )
            }.sortedByDescending { it.name.contains("ESP32", true) || it.name.contains("Smart", true) }
        }.getOrDefault(emptyList())
        _pairedDevices.value = list
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val btAdapter = adapter ?: return
        if (!btAdapter.isEnabled) return
        stopDiscovery()
        _discoveredDevices.value = emptyList()
        _isScanning.value = true

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                        if (device != null && device.address != null) {
                            val item = BluetoothDeviceInfo(
                                name = runCatching { device.name }.getOrNull() ?: "Unknown Device",
                                address = device.address,
                                isBonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
                                rssi = if (rssi != Short.MIN_VALUE.toInt()) rssi else null
                            )
                            val current = _discoveredDevices.value.toMutableList()
                            if (current.none { it.address == item.address }) {
                                current.add(item)
                                _discoveredDevices.value = current
                            }
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        _isScanning.value = false
                    }
                }
            }
        }
        discoveryReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        runCatching { btAdapter.startDiscovery() }.onFailure { _isScanning.value = false }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        runCatching { adapter?.cancelDiscovery() }
        discoveryReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        discoveryReceiver = null
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    suspend fun pairDevice(address: String): Boolean = withContext(Dispatchers.IO) {
        val btAdapter = adapter ?: return@withContext false
        val device = runCatching { btAdapter.getRemoteDevice(address) }.getOrNull() ?: return@withContext false
        if (device.bondState == BluetoothDevice.BOND_BONDED) return@withContext true
        runCatching { device.createBond() }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val btAdapter = adapter ?: return@withContext Result.failure(IllegalStateException("Bluetooth unavailable"))
        if (!btAdapter.isEnabled) return@withContext Result.failure(IllegalStateException("Bluetooth disabled"))

        disconnect()
        runCatching { btAdapter.cancelDiscovery() }

        val device = runCatching { btAdapter.getRemoteDevice(address) }.getOrElse {
            return@withContext Result.failure(it)
        }

        val connectedSocket = withTimeoutOrNull(timeoutMs) {
            runCatching {
                val rfcomm = device.createRfcommSocketToServiceRecord(SPP_UUID)
                rfcomm.connect()
                rfcomm
            }.getOrElse { primaryError ->
                try {
                    val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    val fallback = m.invoke(device, 1) as BluetoothSocket
                    fallback.connect()
                    fallback
                } catch (_: Throwable) {
                    throw primaryError
                }
            }
        }

        if (connectedSocket == null || !connectedSocket.isConnected) {
            runCatching { connectedSocket?.close() }
            return@withContext Result.failure(IllegalStateException("Bluetooth SPP timeout after ${timeoutMs / 1000}s"))
        }

        socket = connectedSocket
        inputStream = connectedSocket.inputStream
        outputStream = connectedSocket.outputStream
        startReaderLoop(connectedSocket.inputStream)

        val name = runCatching { device.name }.getOrNull() ?: address
        Result.success(name)
    }

    private fun startReaderLoop(stream: InputStream) {
        readerJob?.cancel()
        accumulator.clear()
        while (lineChannel.tryReceive().isSuccess) { /* drain */ }

        readerJob = readerScope.launch {
            val buf = ByteArray(1024)
            while (isActive && socket?.isConnected == true) {
                val readCount = runCatching { stream.read(buf) }.getOrElse { -1 }
                if (readCount <= 0) break
                val lines = accumulator.appendChunk(buf, readCount)
                for (line in lines) {
                    lineChannel.trySend(line)
                }
            }
        }
    }

    fun isConnected(): Boolean = socket?.isConnected == true

    suspend fun sendAndReceiveLine(frame: String, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val out = outputStream ?: return@withContext Result.failure(IllegalStateException("Bluetooth SPP not connected"))
            if (socket?.isConnected != true) {
                return@withContext Result.failure(IllegalStateException("Bluetooth socket closed"))
            }

            // Drain any stale unconsumed frames before sending new request
            while (lineChannel.tryReceive().isSuccess) { /* drain */ }

            return@withContext runCatching {
                val bytes = (frame.trim() + "\n").toByteArray(Charsets.US_ASCII)
                out.write(bytes)
                out.flush()

                val line = withTimeoutOrNull(timeoutMs) {
                    lineChannel.receive()
                }
                line ?: throw IllegalStateException("Bluetooth SPP response timeout")
            }
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        accumulator.clear()
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        inputStream = null
        outputStream = null
        socket = null
    }
}
