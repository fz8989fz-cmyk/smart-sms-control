package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.i18n.LocalStrings
import com.example.transport.BluetoothDeviceInfo
import com.example.transport.ConnectionPhase
import com.example.ui.MainViewModel
import com.example.ui.components.LottieOfflineBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionSelectionScreen(
    viewModel: MainViewModel,
    onConnectedNavigateToDashboard: () -> Unit,
    onOpenSettingsDirect: () -> Unit
) {
    val s = LocalStrings.current
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedBluetoothDevices.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredBluetoothDevices.collectAsStateWithLifecycle()
    val isScanning by viewModel.isBluetoothScanning.collectAsStateWithLifecycle()

    val context = androidx.compose.ui.platform.LocalContext.current
    var showNearbyOptions by remember { mutableStateOf(false) }
    var showBtSheet by remember { mutableStateOf(false) }
    var showSmsPermDeniedBanner by remember { mutableStateOf(false) }

    val btPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val smsPermissions = remember {
        arrayOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_PHONE_STATE
        )
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            viewModel.startBluetoothScan()
            showBtSheet = true
        }
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            showSmsPermDeniedBanner = false
            viewModel.refreshActiveSims()
            viewModel.selectRemoteSms()
            onConnectedNavigateToDashboard()
        } else {
            showSmsPermDeniedBanner = true
        }
    }

    LaunchedEffect(connectionState.phase) {
        if (connectionState.phase == ConnectionPhase.CONNECTED) {
            onConnectedNavigateToDashboard()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.appTitle) },
                navigationIcon = {
                    if (showNearbyOptions) {
                        IconButton(onClick = { showNearbyOptions = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenSettingsDirect,
                        modifier = Modifier.testTag("entry_settings_button")
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = s.settingsTitle)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.size(92.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_smart_sms_logo),
                        contentDescription = s.appTitle,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (!showNearbyOptions) s.selectAccessModeTitle else s.chooseNearbyMethod,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = s.selectAccessModeSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(22.dp))

                // Connection progress / error card
                if (connectionState.phase in setOf(
                        ConnectionPhase.CONNECTING,
                        ConnectionPhase.AUTHENTICATING,
                        ConnectionPhase.FALLBACK_TO_WIFI,
                        ConnectionPhase.ERROR
                    )
                ) {
                    val animRes = when (connectionState.phase) {
                        ConnectionPhase.FALLBACK_TO_WIFI -> R.raw.anim_wifi_wave
                        ConnectionPhase.ERROR -> R.raw.anim_error_shake
                        else -> R.raw.anim_bluetooth_pulse
                    }
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (connectionState.phase == ConnectionPhase.ERROR)
                                MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LottieOfflineBadge(rawRes = animRes, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (connectionState.phase) {
                                        ConnectionPhase.FALLBACK_TO_WIFI -> s.autoFallbackWifi
                                        ConnectionPhase.AUTHENTICATING -> s.statusAuthenticating
                                        ConnectionPhase.ERROR -> s.statusError
                                        else -> s.statusConnecting
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(connectionState.statusDetail, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                AnimatedContent(targetState = showNearbyOptions, label = "accessModeSwitch") { nearby ->
                    if (!nearby) {
                        // Initial screen: ONLY Nearby Device & Remote Device (no technical transport names)
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (showSmsPermDeniedBanner) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                    modifier = Modifier.fillMaxWidth().testTag("sms_permission_banner")
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = s.smsPermissionRequired,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        OutlinedButton(
                                            onClick = { smsPermissionLauncher.launch(smsPermissions) },
                                            modifier = Modifier.testTag("grant_sms_permission_button")
                                        ) {
                                            Text(s.grantPermission)
                                        }
                                    }
                                }
                            }

                            ElevatedCard(
                                onClick = { showNearbyOptions = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nearby_device_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(22.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.NearMe,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.nearbyDeviceTitle,
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = s.nearbyDeviceDesc,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            ElevatedCard(
                                onClick = {
                                    val hasSms = viewModel.smsTransport.hasDirectSmsPermissions()
                                    if (hasSms) {
                                        showSmsPermDeniedBanner = false
                                        viewModel.refreshActiveSims()
                                        viewModel.selectRemoteSms()
                                        onConnectedNavigateToDashboard()
                                    } else {
                                        smsPermissionLauncher.launch(smsPermissions)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remote_device_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(22.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.size(56.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.CellTower,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.remoteDeviceTitle,
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = s.remoteDeviceDesc,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Nearby Device options: Bluetooth, Wi-Fi, Auto
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            NearbyMethodCard(
                                title = s.bluetoothOption,
                                subtitle = s.bluetoothOptionDesc,
                                icon = { Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                tag = "nearby_bluetooth_card",
                                onClick = {
                                    btPermissionLauncher.launch(btPermissions)
                                }
                            )
                            NearbyMethodCard(
                                title = s.wifiOption,
                                subtitle = "${s.wifiOptionDesc}\n${s.wifiNoInternetNote}",
                                icon = { Icon(Icons.Default.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                tag = "nearby_wifi_card",
                                onClick = { viewModel.connectWifi() }
                            )
                            NearbyMethodCard(
                                title = s.autoOption,
                                subtitle = "${s.autoOptionDesc} (${settings.bluetoothTimeoutSec}s)",
                                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                                tag = "nearby_auto_card",
                                onClick = { viewModel.connectAuto() }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBtSheet) {
        ModalBottomSheet(onDismissRequest = {
            viewModel.stopBluetoothScan()
            showBtSheet = false
        }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.bluetoothOption, style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(onClick = { viewModel.startBluetoothScan() }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isScanning) s.btScanning else s.retry)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier.height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pairedDevices.isNotEmpty()) {
                        item {
                            Text(s.btPairedDevices, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        items(pairedDevices) { dev ->
                            BluetoothDeviceRow(dev) {
                                viewModel.stopBluetoothScan()
                                showBtSheet = false
                                viewModel.connectBluetooth(dev)
                            }
                        }
                    }
                    if (discoveredDevices.isNotEmpty()) {
                        item {
                            Text(s.btDiscoveredDevices, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                        }
                        items(discoveredDevices) { dev ->
                            BluetoothDeviceRow(dev) {
                                viewModel.stopBluetoothScan()
                                showBtSheet = false
                                viewModel.connectBluetooth(dev)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun NearbyMethodCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    tag: String,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(48.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) { icon() }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BluetoothDeviceRow(device: BluetoothDeviceInfo, onSelect: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleSmall)
                Text(device.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onSelect) {
                Text(LocalStrings.current.connect)
            }
        }
    }
}
