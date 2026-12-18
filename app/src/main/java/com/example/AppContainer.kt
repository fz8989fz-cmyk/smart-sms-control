package com.example

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.export.ReportExporter
import com.example.data.prefs.AppPreferencesRepository
import com.example.security.KeystoreManager
import com.example.transport.BluetoothSppTransport
import com.example.transport.CommandManager
import com.example.transport.SmsDirectTransport
import com.example.transport.WifiLocalTransport

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val keystoreManager = KeystoreManager()
    val database = AppDatabase.getInstance(appContext)
    val dao = database.appDao()
    val preferences = AppPreferencesRepository(appContext, keystoreManager)
    val bluetoothTransport = BluetoothSppTransport(appContext)
    val wifiTransport = WifiLocalTransport(appContext)
    val smsTransport = SmsDirectTransport(appContext)
    val commandManager = CommandManager(
        dao = dao,
        prefs = preferences,
        keystore = keystoreManager,
        bluetoothTransport = bluetoothTransport,
        wifiTransport = wifiTransport,
        smsTransport = smsTransport
    )
    val reportExporter = ReportExporter(appContext, dao, preferences)
}
