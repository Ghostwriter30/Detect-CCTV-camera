package com.example.ui.navigation

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.scanner.BlePermissionHelper
import com.example.ui.AiStudioViewModel
import com.example.ui.CamGuardViewModel
import com.example.ui.CloudVaultViewModel
import com.example.ui.DetectedCamerasViewModel
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.DetectedCamerasScreen
import com.example.ui.screens.DiscoveredDevicesScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.PerimeterGameScreen
import com.example.ui.screens.RadarScreen
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.RadarCyan
import com.example.ui.theme.SafeEmerald

enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    RADAR("radar", R.string.nav_radar, Icons.Filled.Radar, Icons.Outlined.Radar),
    CAMERAS("cameras", R.string.nav_cameras, Icons.Filled.Videocam, Icons.Outlined.Videocam),
    CONTROL("control", R.string.nav_control, Icons.Filled.Tune, Icons.Outlined.Tune),
    AI_HUB("ai_hub", R.string.nav_ai, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    ARCADE("arcade", R.string.nav_arcade, Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports)
}

private const val ROUTE_LOGS = "logs"
private const val ROUTE_DEVICE_LIST = "device_list"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamGuardApp(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    onSignOut: () -> Unit,
    viewModel: CamGuardViewModel = viewModel(key = currentUserId),
    detectedCamerasViewModel: DetectedCamerasViewModel = viewModel(key = currentUserId),
    aiStudioViewModel: AiStudioViewModel = viewModel(key = currentUserId),
    cloudVaultViewModel: CloudVaultViewModel = viewModel(
        key = currentUserId,
        factory = CloudVaultViewModel.provideFactory(currentUserId)
    )
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val detectedCamerasState by detectedCamerasViewModel.uiState.collectAsStateWithLifecycle()
    val aiUiState by aiStudioViewModel.uiState.collectAsStateWithLifecycle()
    val cloudCamerasState by cloudVaultViewModel.camerasState.collectAsStateWithLifecycle()
    val cloudNotesState by cloudVaultViewModel.notesState.collectAsStateWithLifecycle()
    val cloudScoresState by cloudVaultViewModel.gameScoresState.collectAsStateWithLifecycle()
    val vaultNotice by cloudVaultViewModel.vaultNotice.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.RADAR.route
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val requiredPermissions = remember {
        BlePermissionHelper.requiredRuntimePermissions().toTypedArray()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDiagnostics()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshDiagnostics()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    LaunchedEffect(vaultNotice) {
        val notice = vaultNotice
        if (notice != null) {
            snackbarHostState.showSnackbar(notice)
            cloudVaultViewModel.clearNotice()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    navigationIcon = {
                        if (currentRoute == ROUTE_DEVICE_LIST || currentRoute == ROUTE_LOGS) {
                            IconButton(
                                onClick = { navController.popBackStack() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("top_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back"
                                )
                            }
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = when (currentRoute) {
                                    ROUTE_DEVICE_LIST -> stringResource(R.string.nav_device_list)
                                    ROUTE_LOGS -> stringResource(R.string.nav_logs)
                                    else -> stringResource(R.string.app_name)
                                },
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                    },
                    actions = {
                        val badgeColor = when {
                            uiState.activeBreachSignal != null -> AlertCrimson
                            uiState.isShieldActive -> SafeEmerald
                            else -> RadarCyan
                        }
                        Text(
                            text = when {
                                uiState.activeBreachSignal != null -> "ALERT"
                                uiState.isShieldActive -> "${uiState.settings.perimeterMeters.toInt()}m ON"
                                else -> "OFF"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeColor
                        )
                        IconButton(
                            onClick = {
                                navController.navigate(ROUTE_DEVICE_LIST) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("top_device_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Devices,
                                contentDescription = stringResource(R.string.nav_device_list),
                                tint = if (currentRoute == ROUTE_DEVICE_LIST) RadarCyan else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                navController.navigate(ROUTE_LOGS) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("top_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = stringResource(R.string.nav_logs),
                                tint = if (currentRoute == ROUTE_LOGS) RadarCyan else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentRoute == destination.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                        contentDescription = stringResource(destination.labelRes)
                                    )
                                },
                                label = { Text(stringResource(destination.labelRes), maxLines = 1) },
                                modifier = Modifier.testTag("nav_tab_${destination.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentRoute == destination.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                        contentDescription = stringResource(destination.labelRes)
                                    )
                                },
                                label = { Text(stringResource(destination.labelRes)) },
                                modifier = Modifier.testTag("nav_rail_${destination.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppDestination.RADAR.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(AppDestination.RADAR.route) {
                        RadarScreen(
                            uiState = uiState,
                            onToggleShield = { enable ->
                                if (enable && !uiState.diagnostics.hasScanPermissions) {
                                    permissionLauncher.launch(requiredPermissions)
                                } else {
                                    viewModel.toggleShield(enable)
                                }
                            },
                            onRequestPermissions = {
                                permissionLauncher.launch(requiredPermissions)
                            },
                            onEnableBluetooth = {
                                val canRequestEnable = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.BLUETOOTH_CONNECT
                                    ) == PackageManager.PERMISSION_GRANTED
                                if (canRequestEnable) {
                                    enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                } else {
                                    permissionLauncher.launch(requiredPermissions)
                                }
                            },
                            onOpenLocationSettings = {
                                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            },
                            onOpenWifiSettings = {
                                val wifiIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    Intent(Settings.Panel.ACTION_WIFI)
                                } else {
                                    Intent(Settings.ACTION_WIFI_SETTINGS)
                                }
                                context.startActivity(wifiIntent)
                            },
                            onOpenWirelessSettings = {
                                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                            },
                            onPerimeterChange = viewModel::updatePerimeterMeters,
                            onFilterSelect = viewModel::setFilter,
                            onRunLanSweep = viewModel::runManualLanSweep,
                            onInspectSignal = viewModel::inspectSignal,
                            onDeterSignal = viewModel::deterSpecificSignal,
                            onImportSignal = viewModel::importSignalAsAuthorizedCamera
                        )
                    }

                    composable(AppDestination.CAMERAS.route) {
                        DetectedCamerasScreen(
                            uiState = detectedCamerasState,
                            onSourceFilterSelect = detectedCamerasViewModel::setSourceFilter,
                            onStatusFilterSelect = detectedCamerasViewModel::setStatusFilter,
                            onSearchQueryChange = detectedCamerasViewModel::setSearchQuery,
                            onMarkSafe = detectedCamerasViewModel::markCameraSafe,
                            onFlagThreat = detectedCamerasViewModel::flagCameraThreat,
                            onPromoteToControl = { cam ->
                                detectedCamerasViewModel.promoteToAuthorizedControl(cam)
                            },
                            onDeleteCamera = detectedCamerasViewModel::deleteCamera,
                            onClearAll = detectedCamerasViewModel::clearAllDetectedCameras,
                            onOpenDeviceList = {
                                navController.navigate(ROUTE_DEVICE_LIST) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }

                    composable(AppDestination.CONTROL.route) {
                        ControlScreen(
                            uiState = uiState,
                            onAutoDeterrentChange = viewModel::setAutoDeterrent,
                            onSoundAlertChange = viewModel::setSoundAlert,
                            onVibrationChange = viewModel::setVibration,
                            onTorchStrobeChange = viewModel::setTorchStrobe,
                            onTriggerManualDeterrent = viewModel::triggerManualDeterrent,
                            onSaveCamera = viewModel::saveAuthorizedCamera,
                            onToggleCameraPower = viewModel::toggleAuthorizedCameraPower,
                            onPingCamera = viewModel::pingAuthorizedCamera,
                            onDeleteCamera = viewModel::deleteAuthorizedCamera
                        )
                    }

                    composable(AppDestination.AI_HUB.route) {
                        AiStudioScreen(
                            aiViewModel = aiStudioViewModel,
                            aiUiState = aiUiState,
                            cloudVaultViewModel = cloudVaultViewModel,
                            camerasState = cloudCamerasState,
                            notesState = cloudNotesState,
                            scoresState = cloudScoresState,
                            nearbySignals = uiState.signals,
                            localDetectedCameras = detectedCamerasState.allCameras,
                            userDisplayName = userDisplayName,
                            userEmail = userEmail,
                            onSignOut = onSignOut
                        )
                    }

                    composable(AppDestination.ARCADE.route) {
                        PerimeterGameScreen(
                            scoresState = cloudScoresState,
                            onSaveScoreToCloud = cloudVaultViewModel::saveGameScore
                        )
                    }

                    composable(ROUTE_DEVICE_LIST) {
                        DiscoveredDevicesScreen(
                            detectedCameras = detectedCamerasState.allCameras,
                            authorizedCameras = uiState.authorizedCameras,
                            backgroundScanStatus = detectedCamerasState.backgroundScanStatus,
                            periodicWorkState = detectedCamerasState.periodicWorkState,
                            onToggleBackgroundScan = detectedCamerasViewModel::setBackgroundPeriodicScanEnabled,
                            onRunBackgroundScanNow = detectedCamerasViewModel::runBackgroundScanNow,
                            onRefreshStatus = { detectedCamerasViewModel.refreshConnectionStatus() },
                            onToggleConnectionStatus = { key, connected ->
                                detectedCamerasViewModel.setDeviceOnlineStatus(key, connected)
                            }
                        )
                    }

                    composable(ROUTE_LOGS) {
                        LogsScreen(
                            uiState = uiState,
                            onSelectEnvironment = viewModel::setEnvironment,
                            onClearLogs = viewModel::clearDetectionLogs
                        )
                    }
                }
            }
        }
    }
}
